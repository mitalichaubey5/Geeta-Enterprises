package com.geeta.enterprises.service;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.dto.ConvertQuotationRequest;
import com.geeta.enterprises.dto.CustomerRequest;
import com.geeta.enterprises.dto.SaleItemRequest;
import com.geeta.enterprises.dto.SaleRequest;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.ConflictException;
import com.geeta.enterprises.exception.NotFoundException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.SaleRepository;
import com.geeta.enterprises.repository.SettingsRepository;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Dates;
import com.geeta.enterprises.util.Ids;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Numbers;
import com.geeta.enterprises.util.SaleMath;
import com.geeta.enterprises.util.Text;
import com.geeta.enterprises.util.Transactions;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class SaleService {

    private static final Logger log = LoggerFactory.getLogger(SaleService.class);

    private final FirebaseAdmin firebase;
    private final SaleRepository sales;
    private final CustomerService customers;
    private final SettingsRepository settingsRepository;
    private final ZoneId zone;

    public SaleService(
            FirebaseAdmin firebase,
            SaleRepository sales,
            CustomerService customers,
            SettingsRepository settingsRepository,
            @Value("${app.timezone:Asia/Kolkata}") String timezone
    ) {
        this.firebase = firebase;
        this.sales = sales;
        this.customers = customers;
        this.settingsRepository = settingsRepository;
        this.zone = Dates.zone(timezone);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return sales.list(owner, max);
    }

    public Map<String, Object> get(AuthenticatedOwner owner, String saleId) {
        return sales.require(owner, saleId);
    }

    public Map<String, Object> create(AuthenticatedOwner owner, SaleRequest request) {
        if (!Text.blank(request.quotationId())) {
            return createInternal(
                    owner,
                    request.idempotencyKey(),
                    request.amountReceived(),
                    request.paymentMethod(),
                    request.billDate(),
                    request.notes(),
                    null,
                    null,
                    request.quotationId(),
                    true,
                    request.invoiceDiscount(),
                    request.taxType()
            );
        }
        return createInternal(
                owner,
                request.idempotencyKey(),
                request.amountReceived(),
                request.paymentMethod(),
                request.billDate(),
                request.notes(),
                request.items(),
                request.customer(),
                null,
                false,
                request.invoiceDiscount(),
                request.taxType()
        );
    }

    public Map<String, Object> convertQuotation(AuthenticatedOwner owner, String quotationId, ConvertQuotationRequest request) {
        return createInternal(
                owner,
                request.idempotencyKey(),
                request.amountReceived(),
                request.paymentMethod(),
                request.billDate(),
                request.notes(),
                null,
                null,
                quotationId,
                true,
                0d,
                null
        );
    }

    public Map<String, Object> cancel(AuthenticatedOwner owner, String saleId, String reason) {
        String cancellationReason = Text.clean(reason, 500);
        if (cancellationReason.isBlank()) {
            throw new BadRequestException("A cancellation reason is required.");
        }

        Map<String, Object> result = sales.inTransaction(transaction -> {
            DocumentReference saleRef = sales.docRef(CollectionNames.SALES, saleId);
            DocumentReference invoiceRef = sales.docRef(CollectionNames.INVOICES, saleId);
            DocumentSnapshot saleSnapshot = Transactions.get(transaction, saleRef);
            if (!saleSnapshot.exists()) {
                throw new NotFoundException("Sale not found.");
            }
            DocumentSnapshot invoiceSnapshot = Transactions.get(transaction, invoiceRef);
            Map<String, Object> sale = Maps.document(saleSnapshot);
            if (!owner.uid().equals(Maps.string(sale, "ownerId"))) {
                throw new NotFoundException("Sale not found.");
            }
            if ("cancelled".equals(Maps.string(sale, "status"))) {
                return Map.of("saleId", saleId, "status", "cancelled", "alreadyCancelled", true);
            }

            boolean previouslyRestored = Boolean.TRUE.equals(sale.get("stockRestored"));
            List<Map<String, Object>> items = Maps.mapList(sale.get("items"));
            Map<String, Double> restoreQuantities = new LinkedHashMap<>();
            Map<String, String> productNames = new LinkedHashMap<>();
            for (Map<String, Object> item : items) {
                String productId = Maps.string(item, "productId");
                double quantity = Numbers.round2(Maps.number(item, "quantity"));
                if (productId.isBlank() || quantity <= 0) {
                    continue;
                }
                restoreQuantities.merge(productId, quantity, Double::sum);
                productNames.putIfAbsent(productId, Maps.string(item, "productName"));
            }

            List<String> productIds = new ArrayList<>(restoreQuantities.keySet());
            List<DocumentReference> productRefs = new ArrayList<>();
            List<DocumentReference> notificationRefs = new ArrayList<>();
            for (String productId : productIds) {
                productRefs.add(sales.docRef(CollectionNames.PRODUCTS, productId));
                notificationRefs.add(sales.docRef(CollectionNames.NOTIFICATIONS, NotificationService.key(productId)));
            }

            List<DocumentSnapshot> productSnapshots = new ArrayList<>();
            for (DocumentReference ref : productRefs) {
                productSnapshots.add(Transactions.get(transaction, ref));
            }
            List<DocumentSnapshot> notificationSnapshots = new ArrayList<>();
            for (DocumentReference ref : notificationRefs) {
                notificationSnapshots.add(Transactions.get(transaction, ref));
            }

            // Validate every product before writing anything. A foreign product
            // aborts the whole transaction so no cross-owner stock is touched.
            List<RestorePlan> restorePlans = new ArrayList<>();
            boolean missingProduct = false;
            for (int index = 0; index < productIds.size(); index++) {
                DocumentSnapshot productSnapshot = productSnapshots.get(index);
                if (!productSnapshot.exists()) {
                    missingProduct = true;
                    continue;
                }
                Map<String, Object> product = Maps.document(productSnapshot);
                if (!owner.uid().equals(Maps.string(product, "ownerId"))) {
                    throw new NotFoundException("Product not found.");
                }
                String productId = productIds.get(index);
                double previous = Numbers.round2(Maps.number(product, "quantity"));
                double restored = Numbers.round2(restoreQuantities.getOrDefault(productId, 0.0));
                restorePlans.add(new RestorePlan(
                        productRefs.get(index),
                        product,
                        previous,
                        Numbers.round2(previous + restored),
                        notificationRefs.get(index),
                        notificationSnapshots.get(index),
                        productNames.getOrDefault(productId, "")
                ));
            }

            Map<String, Object> salePatch = new LinkedHashMap<>();
            salePatch.put("status", "cancelled");
            salePatch.put("cancelledAt", Timestamp.now());
            salePatch.put("cancellationReason", cancellationReason);
            salePatch.put("stockRestored", previouslyRestored || !missingProduct);
            salePatch.put("updatedAt", Timestamp.now());
            transaction.update(saleRef, salePatch);

            if (invoiceSnapshot.exists() && owner.uid().equals(Maps.string(Maps.document(invoiceSnapshot), "ownerId"))) {
                transaction.update(invoiceRef, Map.of(
                        "status", "cancelled",
                        "cancelledAt", Timestamp.now(),
                        "cancellationReason", cancellationReason,
                        "updatedAt", Timestamp.now()
                ));
            }

            if (!previouslyRestored) {
                for (RestorePlan plan : restorePlans) {
                    Map<String, Object> product = plan.product();
                    double minimum = Maps.number(product, "minimumStock");
                    boolean low = plan.newQuantity() <= minimum;
                    transaction.update(plan.ref(), Map.of(
                            "quantity", plan.newQuantity(),
                            "isLowStock", low,
                            "updatedAt", Timestamp.now()
                    ));

                    Map<String, Object> history = new LinkedHashMap<>();
                    history.put("ownerId", owner.uid());
                    history.put("productId", Maps.string(product, "id"));
                    history.put("productName", plan.productName());
                    history.put("type", "cancellation");
                    history.put("quantityChange", Numbers.round2(plan.newQuantity() - plan.previousQuantity()));
                    history.put("previousQuantity", plan.previousQuantity());
                    history.put("newQuantity", plan.newQuantity());
                    history.put("reason", "Sale " + Maps.string(sale, "invoiceNumber") + " cancelled: " + cancellationReason);
                    history.put("referenceId", saleId);
                    history.put("referenceType", "sale");
                    history.put("createdAt", Timestamp.now());
                    transaction.set(sales.newDocRef(CollectionNames.STOCK_HISTORY), history);

                    boolean active = !Boolean.FALSE.equals(product.get("active"));
                    DocumentSnapshot notificationSnapshot = plan.notificationSnapshot();
                    if (active
                            && notificationSnapshot != null
                            && notificationSnapshot.exists()
                            && NotificationService.canWriteLowStockNotification(notificationSnapshot, owner.uid())
                            && plan.newQuantity() > minimum) {
                        transaction.update(plan.notificationRef(), Map.of(
                                "read", true,
                                "readAt", Timestamp.now(),
                                "resolvedAt", Timestamp.now()
                        ));
                    }
                }
            }

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("saleId", saleId);
            response.put("status", "cancelled");
            response.put("alreadyCancelled", false);
            response.put("alreadyRestored", previouslyRestored);
            response.put("stockRestored", salePatch.get("stockRestored"));
            return response;
        });

        return result;
    }

    private Map<String, Object> createInternal(
            AuthenticatedOwner owner,
            String idempotencyKey,
            Double amountReceived,
            String paymentMethod,
            String billDate,
            String notes,
            List<SaleItemRequest> directItems,
            CustomerRequest directCustomer,
            String quotationId,
            boolean fromQuotation,
            Double invoiceDiscount,
            String taxType
    ) {
        if (!Text.blank(billDate) && Dates.parseDate(billDate) == null) {
            throw new BadRequestException("Bill date must be YYYY-MM-DD.");
        }
        String saleId = Ids.saleId(owner.uid(), idempotencyKey.trim());

        Map<String, Object> result = sales.inTransaction(transaction -> {
            DocumentReference saleRef = sales.docRef(CollectionNames.SALES, saleId);
            DocumentReference invoiceRef = sales.docRef(CollectionNames.INVOICES, saleId);
            DocumentReference settingsRef = sales.docRef(CollectionNames.SETTINGS, owner.uid());
            DocumentReference quotationRef = fromQuotation ? sales.docRef(CollectionNames.QUOTATIONS, quotationId) : null;

            DocumentSnapshot existingSale = Transactions.get(transaction, saleRef);
            if (existingSale.exists()) {
                Map<String, Object> existing = Maps.document(existingSale);
                existing.put("id", saleId);
                existing.put("saleId", saleId);
                existing.put("duplicate", true);
                return existing;
            }

            DocumentSnapshot settingsSnapshot = Transactions.get(transaction, settingsRef);
            Map<String, Object> settings = new LinkedHashMap<>(SettingsRepository.defaults(owner.uid()));
            if (settingsSnapshot.exists()) {
                Map<String, Object> stored = Maps.document(settingsSnapshot);
                if (stored != null) {
                    settings.putAll(stored);
                }
            }

            String resolvedTaxType = SaleMath.normaliseTaxType(
                    taxType,
                    Maps.string(settings, "defaultTaxType", SaleMath.INTRA_STATE)
            );
            double defaultGstRate = Maps.number(settings, "defaultGstRate", 18);

            DocumentSnapshot quoteSnapshot = null;
            Map<String, Object> quote = Map.of();
            if (fromQuotation) {
                quoteSnapshot = Transactions.get(transaction, quotationRef);
                if (!quoteSnapshot.exists()) {
                    throw new NotFoundException("Quotation not found.");
                }
                quote = Maps.document(quoteSnapshot);
                if (!owner.uid().equals(Maps.string(quote, "ownerId"))) {
                    throw new NotFoundException("Quotation not found.");
                }
                String quoteStatus = Maps.string(quote, "status", "draft");
                if ("converted".equals(quoteStatus)) {
                    String convertedSaleId = Maps.string(quote, "convertedSaleId");
                    Map<String, Object> duplicate = new LinkedHashMap<>();
                    duplicate.put("id", convertedSaleId.isBlank() ? null : convertedSaleId);
                    duplicate.put("saleId", convertedSaleId.isBlank() ? null : convertedSaleId);
                    duplicate.put("invoiceNumber", null);
                    duplicate.put("duplicate", true);
                    duplicate.put("message", "This quotation has already been converted.");
                    return duplicate;
                }
                if (Set.of("cancelled", "rejected").contains(quoteStatus)) {
                    throw new BadRequestException("This quotation cannot be converted.");
                }
            }

            List<RequestedItem> requestedItems = fromQuotation
                    ? requestedFromQuote(quote)
                    : requestedFromRequest(directItems);
            Map<String, Object> customer = fromQuotation
                    ? copyCustomer(Maps.map(quote.get("customer")))
                    : copyCustomer(directCustomer);
            if (Maps.string(customer, "name").isBlank()) {
                throw new BadRequestException("Customer name is required.");
            }

            Set<String> productIds = new LinkedHashSet<>();
            for (RequestedItem item : requestedItems) {
                if (!productIds.add(item.productId())) {
                    throw new BadRequestException("Each product can appear only once in a bill.");
                }
            }

            List<DocumentReference> productRefs = new ArrayList<>();
            for (String productId : productIds) {
                productRefs.add(sales.docRef(CollectionNames.PRODUCTS, productId));
            }
            List<DocumentSnapshot> productSnapshots = new ArrayList<>();
            for (DocumentReference ref : productRefs) {
                productSnapshots.add(Transactions.get(transaction, ref));
            }

            List<Map<String, Object>> lines = new ArrayList<>();
            List<ProductUpdate> productUpdates = new ArrayList<>();
            for (int index = 0; index < requestedItems.size(); index++) {
                RequestedItem requested = requestedItems.get(index);
                DocumentSnapshot productSnapshot = productSnapshots.get(index);
                if (!productSnapshot.exists()) {
                    throw new BadRequestException("A product in this bill no longer exists.");
                }
                Map<String, Object> product = Maps.document(productSnapshot);
                if (!owner.uid().equals(Maps.string(product, "ownerId"))) {
                    throw new NotFoundException("Product not found.");
                }
                if (Boolean.FALSE.equals(product.get("active"))) {
                    throw new BadRequestException(Maps.string(product, "name", "This product") + " is archived and cannot be sold.");
                }

                double available = Numbers.round2(Maps.number(product, "quantity"));
                double quantity = Numbers.round2(requested.quantity());
                if (quantity <= 0) {
                    throw new BadRequestException("Quantity for " + Maps.string(product, "name", "product") + " must be greater than zero.");
                }
                if (available < quantity) {
                    throw new BadRequestException("Not enough stock for " + Maps.string(product, "name", "product") + ". Available: " + available + " " + Maps.string(product, "unit") + ".");
                }

                Map<String, Object> line = calculateLine(
                        product,
                        quantity,
                        requested.discount(),
                        requested.rate(),
                        requested.gstRate(),
                        defaultGstRate
                );
                lines.add(line);
                double next = Numbers.round2(available - quantity);
                productUpdates.add(new ProductUpdate(productRefs.get(index), product, next));
            }

            SaleMath.Calculation calculation = SaleMath.calculate(
                    lines,
                    invoiceDiscount == null ? 0 : invoiceDiscount,
                    resolvedTaxType
            );
            lines = new ArrayList<>(calculation.lines());
            Map<String, Object> totals = calculation.totals();
            double received = Math.max(0, Numbers.round2(amountReceived == null ? 0 : amountReceived));
            double grandTotal = Maps.number(totals, "grandTotal");
            double balanceDue = Math.max(0, Numbers.round2(grandTotal - received));
            double changeDue = Math.max(0, Numbers.round2(received - grandTotal));
            String paymentStatus = balanceDue <= 0 ? "paid" : received > 0 ? "partial" : "pending";
            int invoiceCounter = nextCounter(Maps.number(settings, "invoiceCounter"), Maps.number(settings, "invoiceStartNumber", 1));
            String prefix = Maps.string(settings, "invoicePrefix", "GE");
            String invoiceNumber = prefix + "-" + String.format("%04d", invoiceCounter);
            Timestamp billTimestamp = Dates.billTimestamp(billDate, zone);
            Timestamp now = Timestamp.now();

            Map<String, Object> saleDocument = new LinkedHashMap<>();
            saleDocument.put("ownerId", owner.uid());
            saleDocument.put("invoiceNumber", invoiceNumber);
            saleDocument.put("quotationId", fromQuotation ? quotationId : null);
            saleDocument.put("customer", customer);
            saleDocument.put("items", lines);
            saleDocument.putAll(totals);
            saleDocument.put("amountReceived", received);
            saleDocument.put("balanceDue", balanceDue);
            saleDocument.put("changeDue", changeDue);
            saleDocument.put("paymentStatus", paymentStatus);
            saleDocument.put("paymentMethod", Text.clean(paymentMethod, 40).isBlank() ? "Cash" : Text.clean(paymentMethod, 40));
            saleDocument.put("notes", Text.clean(notes, 1000));
            saleDocument.put("status", "completed");
            saleDocument.put("stockRestored", false);
            saleDocument.put("idempotencyKey", idempotencyKey);
            saleDocument.put("billDate", billTimestamp);
            saleDocument.put("createdAt", now);
            saleDocument.put("updatedAt", now);

            List<NotificationTarget> notificationTargets = new ArrayList<>();
            for (ProductUpdate update : productUpdates) {
                if (update.nextQuantity() <= Maps.number(update.product(), "minimumStock")) {
                    DocumentReference notificationRef = sales.docRef(CollectionNames.NOTIFICATIONS, NotificationService.key(Maps.string(update.product(), "id")));
                    notificationTargets.add(new NotificationTarget(notificationRef, update.product()));
                }
            }
            List<DocumentSnapshot> notificationSnapshots = new ArrayList<>();
            for (NotificationTarget target : notificationTargets) {
                notificationSnapshots.add(Transactions.get(transaction, target.ref()));
            }

            transaction.set(saleRef, saleDocument);
            Map<String, Object> invoiceDocument = new LinkedHashMap<>(saleDocument);
            invoiceDocument.put("saleId", saleId);
            invoiceDocument.put("generatedAt", now);
            transaction.set(invoiceRef, invoiceDocument);
            transaction.set(settingsRef, Map.of(
                    "ownerId", owner.uid(),
                    "invoiceCounter", invoiceCounter,
                    "updatedAt", now
            ), com.google.cloud.firestore.SetOptions.merge());

            for (ProductUpdate update : productUpdates) {
                boolean low = update.nextQuantity() <= Maps.number(update.product(), "minimumStock");
                transaction.update(update.ref(), Map.of(
                        "quantity", update.nextQuantity(),
                        "isLowStock", low,
                        "updatedAt", now
                ));

                Map<String, Object> history = new LinkedHashMap<>();
                history.put("ownerId", owner.uid());
                history.put("productId", Maps.string(update.product(), "id"));
                history.put("productName", Maps.string(update.product(), "name"));
                history.put("type", "sale");
                history.put("quantityChange", Numbers.round2(Maps.number(update.product(), "quantity") - update.nextQuantity()) * -1);
                history.put("previousQuantity", Numbers.round2(Maps.number(update.product(), "quantity")));
                history.put("newQuantity", update.nextQuantity());
                history.put("reason", "Sale " + invoiceNumber);
                history.put("referenceId", saleId);
                history.put("referenceType", "sale");
                history.put("createdAt", now);
                transaction.set(sales.newDocRef(CollectionNames.STOCK_HISTORY), history);
            }

            for (int index = 0; index < notificationTargets.size(); index++) {
                NotificationTarget target = notificationTargets.get(index);
                DocumentSnapshot existingNotification = notificationSnapshots.get(index);
                if (!NotificationService.canWriteLowStockNotification(existingNotification, owner.uid())) {
                    continue;
                }
                boolean needsRefresh = !existingNotification.exists()
                        || Boolean.TRUE.equals(existingNotification.getData() == null ? null : existingNotification.getData().get("read"));
                if (needsRefresh) {
                    transaction.set(target.ref(), NotificationService.lowStockPayload(owner, target.product()));
                }
            }

            if (fromQuotation) {
                List<Object> history = new ArrayList<>();
                Object storedHistory = quote.get("statusHistory");
                if (storedHistory instanceof List<?> list) {
                    history.addAll(list);
                }
                Map<String, Object> converted = new LinkedHashMap<>();
                converted.put("status", "converted");
                converted.put("at", now);
                converted.put("saleId", saleId);
                converted.put("saleNumber", invoiceNumber);
                history.add(converted);
                transaction.update(quotationRef, Map.of(
                        "status", "converted",
                        "convertedSaleId", saleId,
                        "convertedAt", now,
                        "statusHistory", history,
                        "updatedAt", now
                ));
            }

            Map<String, Object> response = new LinkedHashMap<>(saleDocument);
            response.put("saleId", saleId);
            response.put("id", saleId);
            response.put("duplicate", false);
            response.put("customerSnapshot", customer);
            return response;
        });

        syncCustomerDirectory(owner, result);
        return result;
    }

    /**
     * Customer directory writes are best-effort after a sale has committed.
     * A phone reservation conflict is reported in the response instead of
     * turning the committed sale into a failure.
     */
    void syncCustomerDirectory(AuthenticatedOwner owner, Map<String, Object> result) {
        if (Boolean.TRUE.equals(result.get("duplicate"))) {
            return;
        }
        try {
            CustomerRequest directoryCustomer = new CustomerRequest(
                    Maps.string(Maps.map(result.get("customer")), "name"),
                    Maps.string(Maps.map(result.get("customer")), "phone"),
                    Maps.string(Maps.map(result.get("customer")), "gstin"),
                    Maps.string(Maps.map(result.get("customer")), "address")
            );
            customers.upsert(owner, directoryCustomer);
        } catch (ConflictException exception) {
            log.warn("Committed sale customer-directory synchronization hit a phone reservation conflict; customer was not updated.");
            result.put("customerDirectoryConflict", true);
        } catch (RuntimeException exception) {
            log.warn("Customer directory update failed after a completed sale: {}", exception.getClass().getSimpleName());
        }
    }

    private List<RequestedItem> requestedFromRequest(List<SaleItemRequest> items) {
        if (items == null || items.isEmpty()) {
            throw new BadRequestException("Add at least one product to the bill.");
        }
        List<RequestedItem> result = new ArrayList<>();
        for (SaleItemRequest item : items) {
            result.add(new RequestedItem(
                    Text.clean(item.productId(), 200),
                    item.quantity() == null ? 0 : item.quantity(),
                    item.discount() == null ? 0 : item.discount(),
                    item.rate(),
                    item.gstRate()
            ));
        }
        return result;
    }

    private List<RequestedItem> requestedFromQuote(Map<String, Object> quote) {
        List<Map<String, Object>> items = Maps.mapList(quote.get("items"));
        if (items.isEmpty()) {
            throw new BadRequestException("This quotation has no items to convert.");
        }
        List<RequestedItem> result = new ArrayList<>();
        for (Map<String, Object> item : items) {
            result.add(new RequestedItem(
                    Maps.string(item, "productId"),
                    Maps.number(item, "quantity"),
                    Maps.number(item, "discount"),
                    Maps.number(item, "rate"),
                    Maps.number(item, "gstRate", 18)
            ));
        }
        return result;
    }

    private Map<String, Object> copyCustomer(Map<String, Object> customer) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("name", Maps.string(customer, "name", "Walk-in customer"));
        result.put("phone", Maps.string(customer, "phone"));
        result.put("gstin", Maps.string(customer, "gstin"));
        result.put("address", Maps.string(customer, "address"));
        return result;
    }

    private Map<String, Object> copyCustomer(com.geeta.enterprises.dto.CustomerRequest customer) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("name", Text.clean(customer.name(), 120));
        result.put("phone", Text.clean(customer.phone(), 30));
        result.put("gstin", Text.clean(customer.gstin(), 30));
        result.put("address", Text.clean(customer.address(), 300));
        return result;
    }

    private Map<String, Object> calculateLine(
            Map<String, Object> product,
            double quantity,
            double requestedDiscount,
            Double requestedRate,
            Double requestedGstRate,
            double defaultGstRate
    ) {
        double rate = requestedRate != null ? Numbers.round2(requestedRate) : Numbers.round2(Maps.number(product, "sellingPrice"));
        double gstRate = requestedGstRate != null
                ? requestedGstRate
                : Maps.number(product, "gstRate", Numbers.round2(defaultGstRate));
        if (rate < 0) {
            throw new BadRequestException("Rate for " + Maps.string(product, "name", "product") + " cannot be negative.");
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

    private int nextCounter(double current, double startNumber) {
        return (int) Math.max(Math.floor(current), Math.max(1, Math.floor(startNumber)) - 1) + 1;
    }

    private record RequestedItem(String productId, double quantity, double discount, Double rate, Double gstRate) {
    }

    private record ProductUpdate(DocumentReference ref, Map<String, Object> product, double nextQuantity) {
    }

    private record NotificationTarget(DocumentReference ref, Map<String, Object> product) {
    }

    private record RestorePlan(
            DocumentReference ref,
            Map<String, Object> product,
            double previousQuantity,
            double newQuantity,
            DocumentReference notificationRef,
            DocumentSnapshot notificationSnapshot,
            String productName
    ) {
    }
}
