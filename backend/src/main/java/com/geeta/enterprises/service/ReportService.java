package com.geeta.enterprises.service;

import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.ProductRepository;
import com.geeta.enterprises.repository.SaleRepository;
import com.geeta.enterprises.repository.StockHistoryRepository;
import com.geeta.enterprises.util.Dates;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Numbers;
import com.geeta.enterprises.util.Text;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
public class ReportService {

    private final SaleRepository sales;
    private final ProductRepository products;
    private final StockHistoryRepository stockHistory;
    private final AttendanceService attendance;
    private final ZoneId zone;

    public ReportService(
            SaleRepository sales,
            ProductRepository products,
            StockHistoryRepository stockHistory,
            AttendanceService attendance,
            @Value("${app.timezone:Asia/Kolkata}") String timezone
    ) {
        this.sales = sales;
        this.products = products;
        this.stockHistory = stockHistory;
        this.attendance = attendance;
        this.zone = Dates.zone(timezone);
    }

    public Map<String, Object> salesReport(AuthenticatedOwner owner, String from, String to) {
        validateRange(from, to);
        List<Map<String, Object>> rows = sales.list(owner, 2000).stream()
                .filter(sale -> inRange(Maps.timestamp(sale, "billDate"), from, to))
                .toList();

        double gross = 0;
        double taxable = 0;
        double gst = 0;
        double discount = 0;
        double collected = 0;
        double pending = 0;
        int cancelled = 0;
        Map<String, Map<String, Object>> gstByRate = new TreeMap<>();

        for (Map<String, Object> sale : rows) {
            if ("cancelled".equals(Maps.string(sale, "status"))) {
                cancelled++;
                continue;
            }
            gross += Maps.number(sale, "grandTotal");
            taxable += Maps.number(sale, "taxableAmount");
            gst += Maps.number(sale, "gstTotal");
            discount += Maps.number(sale, "discountTotal");
            collected += Maps.number(sale, "amountReceived");
            pending += Maps.number(sale, "balanceDue");

            for (Map<String, Object> item : Maps.mapList(sale.get("items"))) {
                String rate = String.valueOf(Numbers.round2(Maps.number(item, "gstRate")));
                Map<String, Object> bucket = gstByRate.computeIfAbsent(rate, key -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("gstRate", Numbers.round2(Maps.number(item, "gstRate")));
                    row.put("taxable", 0d);
                    row.put("gst", 0d);
                    return row;
                });
                bucket.put("taxable", Numbers.round2(Maps.number(bucket, "taxable") + Maps.number(item, "taxable")));
                bucket.put("gst", Numbers.round2(Maps.number(bucket, "gst") + Maps.number(item, "gstAmount")));
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("invoices", rows.size());
        summary.put("cancelled", cancelled);
        summary.put("grossSales", Numbers.round2(gross));
        summary.put("taxableSales", Numbers.round2(taxable));
        summary.put("gstCollected", Numbers.round2(gst));
        summary.put("discounts", Numbers.round2(discount));
        summary.put("amountCollected", Numbers.round2(collected));
        summary.put("pendingAmount", Numbers.round2(pending));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("from", from);
        result.put("to", to);
        result.put("rows", rows);
        result.put("summary", summary);
        result.put("gstBreakdown", new ArrayList<>(gstByRate.values()));
        return result;
    }

    public Map<String, Object> inventoryReport(AuthenticatedOwner owner) {
        List<Map<String, Object>> rows = products.list(owner, true, 1000);
        double purchaseValue = 0;
        double retailValue = 0;
        int lowStock = 0;
        int outOfStock = 0;
        for (Map<String, Object> product : rows) {
            double quantity = Maps.number(product, "quantity");
            purchaseValue += quantity * Maps.number(product, "purchasePrice");
            retailValue += quantity * Maps.number(product, "sellingPrice");
            if (!Boolean.FALSE.equals(product.get("active")) && NotificationService.isLowStock(product)) {
                lowStock++;
                if (quantity <= 0) {
                    outOfStock++;
                }
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("products", rows.size());
        summary.put("lowStock", lowStock);
        summary.put("outOfStock", outOfStock);
        summary.put("purchaseValue", Numbers.round2(purchaseValue));
        summary.put("retailValue", Numbers.round2(retailValue));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("summary", summary);
        return result;
    }

    public Map<String, Object> paymentsReport(AuthenticatedOwner owner, String from, String to) {
        validateRange(from, to);
        List<Map<String, Object>> rows = sales.list(owner, 2000).stream()
                .filter(sale -> !"cancelled".equals(Maps.string(sale, "status")))
                .filter(sale -> inRange(Maps.timestamp(sale, "billDate"), from, to))
                .toList();
        List<Map<String, Object>> pending = rows.stream()
                .filter(sale -> Maps.number(sale, "balanceDue") > 0)
                .toList();
        double total = rows.stream().mapToDouble(sale -> Maps.number(sale, "grandTotal")).sum();
        double received = rows.stream().mapToDouble(sale -> Maps.number(sale, "amountReceived")).sum();
        double balance = pending.stream().mapToDouble(sale -> Maps.number(sale, "balanceDue")).sum();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("invoices", rows.size());
        summary.put("pendingInvoices", pending.size());
        summary.put("totalBilled", Numbers.round2(total));
        summary.put("amountReceived", Numbers.round2(received));
        summary.put("pendingAmount", Numbers.round2(balance));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("from", from);
        result.put("to", to);
        result.put("rows", pending);
        result.put("summary", summary);
        return result;
    }

    public Map<String, Object> attendanceReport(AuthenticatedOwner owner, String month) {
        return attendance.summary(owner, month, 2000);
    }

    public Map<String, Object> stockHistoryReport(AuthenticatedOwner owner, String productId, String from, String to) {
        validateRange(from, to);
        List<Map<String, Object>> rows = stockHistory.list(owner, productId, 1000).stream()
                .filter(record -> inRange(Maps.timestamp(record, "createdAt"), from, to))
                .toList();
        double added = 0;
        double removed = 0;
        for (Map<String, Object> row : rows) {
            double change = Maps.number(row, "quantityChange");
            if (change >= 0) {
                added += change;
            } else {
                removed += Math.abs(change);
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("records", rows.size());
        summary.put("quantityAdded", Numbers.round2(added));
        summary.put("quantityRemoved", Numbers.round2(removed));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("productId", productId);
        result.put("from", from);
        result.put("to", to);
        result.put("rows", rows);
        result.put("summary", summary);
        return result;
    }

    private boolean inRange(com.google.cloud.Timestamp timestamp, String from, String to) {
        if (timestamp == null) {
            return Text.blank(from) && Text.blank(to);
        }
        String date = Dates.dateKey(timestamp, zone);
        if (!Text.blank(from) && date.compareTo(from) < 0) {
            return false;
        }
        return Text.blank(to) || date.compareTo(to) <= 0;
    }

    private void validateRange(String from, String to) {
        if (!Text.blank(from) && Dates.parseDate(from) == null) {
            throw new BadRequestException("From date must be YYYY-MM-DD.");
        }
        if (!Text.blank(to) && Dates.parseDate(to) == null) {
            throw new BadRequestException("To date must be YYYY-MM-DD.");
        }
        if (!Text.blank(from) && !Text.blank(to) && from.compareTo(to) > 0) {
            throw new BadRequestException("From date cannot be after the to date.");
        }
    }
}
