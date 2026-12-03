package com.geeta.enterprises.service;

import com.geeta.enterprises.dto.ConvertQuotationRequest;
import com.geeta.enterprises.dto.QuotationItemRequest;
import com.geeta.enterprises.dto.QuotationRequest;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.QuotationRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Dates;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Numbers;
import com.geeta.enterprises.util.Text;
import com.geeta.enterprises.util.Transactions;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class QuotationService {

    private static final Set<String> EDITABLE_STATUSES = Set.of("draft", "sent", "accepted", "rejected");
    private static final Set<String> ALL_STATUSES = Set.of("draft", "sent", "accepted", "rejected", "cancelled", "converted");
    private static final Set<String> STATUSES_ALLOWED_VIA_PATCH = Set.of("draft", "sent", "accepted", "rejected", "cancelled");

    private final QuotationRepository quotations;
    private final SettingsRepository settingsRepository;
    private final SaleService sales;

    public QuotationService(QuotationRepository quotations, SettingsRepository settingsRepository, SaleService sales) {
        this.quotations = quotations;
        this.settingsRepository = settingsRepository;
        this.sales = sales;
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return quotations.list(owner, max);
    }

    public Map<String, Object> get(AuthenticatedOwner owner, String quotationId) {
        return quotations.require(owner, quotationId);
    }

    public Map<String, Object> create(AuthenticatedOwner owner, QuotationRequest request) {
        validateValidUntil(request.validUntil());
        DocumentReference quoteRef = quotations.newDocRef(CollectionNames.QUOTATIONS);
        return quotations.inTransaction(transaction -> {
            DocumentReference settingsRef = quotations.docRef(CollectionNames.SETTINGS, owner.uid());
            DocumentSnapshot settingsSnapshot = Transactions.get(transaction, settingsRef);
            Map<String, Object> settings = new LinkedHashMap<>(SettingsRepository.defaults(owner.uid()));
            if (settingsSnapshot.exists()) {
                Map<String, Object> stored = Maps.document(settingsSnapshot);
                if (stored != null) {
                    settings.putAll(stored);
                }
            }

            Map<String, Object> customer = customer(request);
            List<Map<String, Object>> lines = lines(owner, request.items(), transaction);
            Map<String, Object> totals = totals(lines);
            int counter = nextCounter(Maps.number(settings, "quotationCounter"), 1);
            String prefix = Maps.string(settings, "quotationPrefix", "QTN");
            String quotationNumber = prefix + "-" + String.format("%04d", counter);
            String status = normalStatus(request.status(), "draft");
            Timestamp now = Timestamp.now();

            Map<String, Object> document = new LinkedHashMap<>();
            document.put("ownerId", owner.uid());
            document.put("quotationNumber", quotationNumber);
            document.put("customer", customer);
            document.put("items", lines);
            document.putAll(totals);
            document.put("notes", Text.clean(request.notes(), 1000));
            document.put("validUntil", Text.clean(request.validUntil(), 20));
            document.put("status", status);
            document.put("statusHistory", List.of(Map.of("status", status, "at", now)));
            document.put("convertedSaleId", null);
            document.put("createdAt", now);
            document.put("updatedAt", now);

            transaction.set(quoteRef, document);
            transaction.set(settingsRef, Map.of(
                    "ownerId", owner.uid(),
                    "quotationCounter", counter,
                    "updatedAt", now
            ), com.google.cloud.firestore.SetOptions.merge());

            Map<String, Object> response = new LinkedHashMap<>(document);
            response.put("id", quoteRef.getId());
            return response;
        });
    }

    public Map<String, Object> update(AuthenticatedOwner owner, String quotationId, QuotationRequest request) {
        validateValidUntil(request.validUntil());
        return quotations.inTransaction(transaction -> {
            DocumentReference quoteRef = quotations.docRef(CollectionNames.QUOTATIONS, quotationId);
            DocumentSnapshot snapshot = Transactions.get(transaction, quoteRef);
            if (!snapshot.exists()) {
                throw new NotFoundException("Quotation not found.");
            }
            Map<String, Object> current = Maps.document(snapshot);
            if (!owner.uid().equals(Maps.string(current, "ownerId"))) {
                throw new NotFoundException("Quotation not found.");
            }
            String currentStatus = Maps.string(current, "status", "draft");
            if ("converted".equals(currentStatus)) {
                throw new BadRequestException("A converted quotation cannot be edited.");
            }
            if ("cancelled".equals(currentStatus)) {
                throw new BadRequestException("A cancelled quotation cannot be edited.");
            }

            Map<String, Object> customer = customer(request);
            List<Map<String, Object>> lines = lines(owner, request.items(), transaction);
            Map<String, Object> totals = totals(lines);
            String nextStatus = normalStatus(request.status(), currentStatus);
            Timestamp now = Timestamp.now();

            Map<String, Object> patch = new LinkedHashMap<>();
            patch.put("customer", customer);
            patch.put("items", lines);
            patch.putAll(totals);
            patch.put("notes", Text.clean(request.notes(), 1000));
            patch.put("validUntil", Text.clean(request.validUntil(), 20));
            patch.put("status", nextStatus);
            patch.put("updatedAt", now);
            if (!nextStatus.equals(currentStatus)) {
                List<Object> history = new ArrayList<>();
                Object stored = current.get("statusHistory");
                if (stored instanceof List<?> list) {
                    history.addAll(list);
                }
                history.add(Map.of("status", nextStatus, "at", now));
                patch.put("statusHistory", history);
            }

            transaction.update(quoteRef, patch);
            Map<String, Object> response = new LinkedHashMap<>(current);
            response.putAll(patch);
            response.put("id", quotationId);
            return response;
        });
    }

    public Map<String, Object> updateStatus(AuthenticatedOwner owner, String quotationId, String requestedStatus) {
        String status = Text.clean(requestedStatus, 20);
        if (!ALL_STATUSES.contains(status)) {
            throw new BadRequestException("Choose a valid quotation status.");
        }
        return quotations.inTransaction(transaction -> {
            DocumentReference quoteRef = quotations.docRef(CollectionNames.QUOTATIONS, quotationId);
            DocumentSnapshot snapshot = Transactions.get(transaction, quoteRef);
            if (!snapshot.exists()) {
                throw new NotFoundException("Quotation not found.");
            }
            Map<String, Object> current = Maps.document(snapshot);
            if (!owner.uid().equals(Maps.string(current, "ownerId"))) {
                throw new NotFoundException("Quotation not found.");
            }
            String currentStatus = Maps.string(current, "status", "draft");
            if ("cancelled".equals(currentStatus)) {
                throw new BadRequestException("A cancelled quotation cannot change status.");
            }
            if ("converted".equals(currentStatus)) {
                throw new BadRequestException("A converted quotation cannot change status.");
            }
            if (!STATUSES_ALLOWED_VIA_PATCH.contains(status)) {
                throw new BadRequestException("Use the convert action to mark a quotation as converted.");
            }

            Timestamp now = Timestamp.now();
            List<Object> history = new ArrayList<>();
            Object stored = current.get("statusHistory");
            if (stored instanceof List<?> list) {
                history.addAll(list);
            }
            if (!status.equals(Maps.string(current, "status"))) {
                history.add(Map.of("status", status, "at", now));
            }

            Map<String, Object> patch = new LinkedHashMap<>();
            patch.put("status", status);
            patch.put("statusHistory", history);
            patch.put("updatedAt", now);
            transaction.update(quoteRef, patch);
            current.putAll(patch);
            return current;
        });
    }

    public Map<String, Object> cancel(AuthenticatedOwner owner, String quotationId, String reason) {
        String cancellationReason = Text.clean(reason, 500);
        if (cancellationReason.isBlank()) {
            throw new BadRequestException("A cancellation reason is required.");
        }
        return quotations.inTransaction(transaction -> {
            DocumentReference quoteRef = quotations.docRef(CollectionNames.QUOTATIONS, quotationId);
            DocumentSnapshot snapshot = Transactions.get(transaction, quoteRef);
            if (!snapshot.exists()) {
                throw new NotFoundException("Quotation not found.");
            }
            Map<String, Object> current = Maps.document(snapshot);
            if (!owner.uid().equals(Maps.string(current, "ownerId"))) {
                throw new NotFoundException("Quotation not found.");
            }
            String currentStatus = Maps.string(current, "status", "draft");
            if ("cancelled".equals(currentStatus)) {
                return current;
            }
            if ("converted".equals(currentStatus)) {
                throw new BadRequestException("A converted quotation cannot be cancelled.");
            }

            Timestamp now = Timestamp.now();
            List<Object> history = new ArrayList<>();
            Object stored = current.get("statusHistory");
            if (stored instanceof List<?> list) {
                history.addAll(list);
            }
            history.add(Map.of("status", "cancelled", "at", now, "reason", cancellationReason));

            Map<String, Object> patch = new LinkedHashMap<>();
            patch.put("status", "cancelled");
            patch.put("cancellationReason", cancellationReason);
            patch.put("cancelledAt", now);
            patch.put("statusHistory", history);
            patch.put("updatedAt", now);
            transaction.update(quoteRef, patch);
            current.putAll(patch);
            return current;
        });
    }

    public Map<String, Object> convert(AuthenticatedOwner owner, String quotationId, ConvertQuotationRequest request) {
        return sales.convertQuotation(owner, quotationId, request);
    }

    private Map<String, Object> customer(QuotationRequest request) {
        String name = Text.clean(request.customer().name(), 120);
        if (name.isBlank()) {
            throw new BadRequestException("Customer name is required.");
        }
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", name);
        customer.put("phone", Text.clean(request.customer().phone(), 30));
        customer.put("gstin", Text.clean(request.customer().gstin(), 30));
        customer.put("address", Text.clean(request.customer().address(), 300));
        return customer;
    }

    private List<Map<String, Object>> lines(AuthenticatedOwner owner, List<QuotationItemRequest> requestedItems, com.google.cloud.firestore.Transaction transaction) {
        Set<String> productIds = new LinkedHashSet<>();
        for (QuotationItemRequest item : requestedItems) {
            if (!productIds.add(item.productId())) {
                throw new BadRequestException("Each product can appear only once in a quotation.");
            }
        }
        List<DocumentReference> refs = new ArrayList<>();
        for (String productId : productIds) {
            refs.add(quotations.docRef(CollectionNames.PRODUCTS, productId));
        }
        List<DocumentSnapshot> snapshots = new ArrayList<>();
        for (DocumentReference ref : refs) {
            snapshots.add(Transactions.get(transaction, ref));
        }

        List<Map<String, Object>> lines = new ArrayList<>();
        for (int index = 0; index < requestedItems.size(); index++) {
            QuotationItemRequest requested = requestedItems.get(index);
            DocumentSnapshot snapshot = snapshots.get(index);
            if (!snapshot.exists()) {
                throw new BadRequestException("A product in this quotation no longer exists.");
            }
            Map<String, Object> product = Maps.document(snapshot);
            if (!owner.uid().equals(Maps.string(product, "ownerId"))) {
                throw new NotFoundException("Product not found.");
            }
            if (Boolean.FALSE.equals(product.get("active"))) {
                throw new BadRequestException(Maps.string(product, "name", "This product") + " is archived and cannot be quoted.");
            }
            double quantity = Numbers.round2(requested.quantity() == null ? 0 : requested.quantity());
            if (quantity <= 0) {
                throw new BadRequestException("Quantity must be greater than zero.");
            }
            lines.add(calculateLine(product, quantity, requested.discount() == null ? 0 : requested.discount(), requested.rate(), requested.gstRate()));
        }
        return lines;
    }

    private Map<String, Object> calculateLine(Map<String, Object> product, double quantity, double requestedDiscount, Double requestedRate, Double requestedGstRate) {
        double rate = requestedRate != null ? Numbers.round2(requestedRate) : Numbers.round2(Maps.number(product, "sellingPrice"));
        double gstRate = requestedGstRate != null ? requestedGstRate : Maps.number(product, "gstRate", 18);
        if (rate < 0) {
            throw new BadRequestException("Rate cannot be negative.");
        }
        if (gstRate < 0 || gstRate > 50) {
            throw new BadRequestException("GST rate must be between 0 and 50.");
        }
        double gross = Numbers.round2(quantity * rate);
        double discount = Math.min(gross, Math.max(0, Numbers.round2(requestedDiscount)));
        double taxable = Numbers.round2(gross - discount);
        double gstAmount = Numbers.round2((taxable * gstRate) / 100);

        Map<String, Object> line = new LinkedHashMap<>();
        line.put("productId", Maps.string(product, "id"));
        line.put("productName", Maps.string(product, "name"));
        line.put("productCode", Maps.string(product, "code"));
        line.put("hsnCode", Maps.string(product, "hsnCode"));
        line.put("unit", Maps.string(product, "unit", "Piece"));
        line.put("quantity", Numbers.round2(quantity));
        line.put("rate", rate);
        line.put("discount", discount);
        line.put("gstRate", Numbers.round2(gstRate));
        line.put("gross", gross);
        line.put("taxable", taxable);
        line.put("gstAmount", gstAmount);
        line.put("total", Numbers.round2(taxable + gstAmount));
        return line;
    }

    private Map<String, Object> totals(List<Map<String, Object>> lines) {
        double subtotal = 0;
        double discountTotal = 0;
        double taxableAmount = 0;
        double gstTotal = 0;
        for (Map<String, Object> line : lines) {
            subtotal += Maps.number(line, "gross");
            discountTotal += Maps.number(line, "discount");
            taxableAmount += Maps.number(line, "taxable");
            gstTotal += Maps.number(line, "gstAmount");
        }
        gstTotal = Numbers.round2(gstTotal);
        // Match SaleMath: round the GST total first, then put the leftover paisa in SGST.
        double cgstAmount = Numbers.round2(gstTotal / 2);
        double sgstAmount = Numbers.round2(gstTotal - cgstAmount);

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("subtotal", Numbers.round2(subtotal));
        totals.put("discountTotal", Numbers.round2(discountTotal));
        totals.put("taxableAmount", Numbers.round2(taxableAmount));
        totals.put("gstTotal", gstTotal);
        totals.put("cgstAmount", cgstAmount);
        totals.put("sgstAmount", sgstAmount);
        totals.put("grandTotal", Numbers.round2(taxableAmount + gstTotal));
        return totals;
    }

    private void validateValidUntil(String value) {
        if (!Text.blank(value) && Dates.parseDate(value) == null) {
            throw new BadRequestException("Valid-until date must be YYYY-MM-DD.");
        }
    }

    private String normalStatus(String value, String fallback) {
        String status = Text.clean(value, 20);
        if (status.isBlank()) {
            return fallback;
        }
        if (!EDITABLE_STATUSES.contains(status)) {
            throw new BadRequestException("Choose a valid quotation status.");
        }
        return status;
    }

    private int nextCounter(double current, double startNumber) {
        return (int) Math.max(Math.floor(current), Math.max(1, Math.floor(startNumber)) - 1) + 1;
    }
}
