package com.geeta.enterprises.service;

import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.AttendanceRepository;
import com.geeta.enterprises.repository.ProductRepository;
import com.geeta.enterprises.repository.SaleRepository;
import com.geeta.enterprises.repository.StockHistoryRepository;
import com.geeta.enterprises.repository.WorkerRepository;
import com.geeta.enterprises.util.Dates;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Numbers;
import com.google.cloud.Timestamp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DashboardService {

    private final SaleRepository sales;
    private final ProductRepository products;
    private final WorkerRepository workers;
    private final AttendanceRepository attendance;
    private final StockHistoryRepository stockHistory;
    private final ZoneId zone;

    public DashboardService(
            SaleRepository sales,
            ProductRepository products,
            WorkerRepository workers,
            AttendanceRepository attendance,
            StockHistoryRepository stockHistory,
            @Value("${app.timezone:Asia/Kolkata}") String timezone
    ) {
        this.sales = sales;
        this.products = products;
        this.workers = workers;
        this.attendance = attendance;
        this.stockHistory = stockHistory;
        this.zone = Dates.zone(timezone);
    }

    public Map<String, Object> summary(AuthenticatedOwner owner) {
        String today = Dates.todayKey(zone);
        String monthPrefix = today.substring(0, 7);

        List<Map<String, Object>> allProducts = products.list(owner, true, 1000);
        List<Map<String, Object>> activeProducts = allProducts.stream()
                .filter(product -> !Boolean.FALSE.equals(product.get("active")))
                .toList();
        List<Map<String, Object>> allSales = sales.list(owner, 2000).stream()
                .filter(sale -> !"cancelled".equals(Maps.string(sale, "status")))
                .toList();
        List<Map<String, Object>> activeWorkers = workers.list(owner, false, 500);
        List<Map<String, Object>> todaySales = allSales.stream()
                .filter(sale -> today.equals(Dates.dateKey(Maps.timestamp(sale, "billDate"), zone)))
                .toList();
        List<Map<String, Object>> monthSales = allSales.stream()
                .filter(sale -> Dates.dateKey(Maps.timestamp(sale, "billDate"), zone).startsWith(monthPrefix))
                .toList();
        List<Map<String, Object>> pending = allSales.stream()
                .filter(sale -> Maps.number(sale, "balanceDue") > 0)
                .toList();
        List<Map<String, Object>> lowStock = activeProducts.stream()
                .filter(NotificationService::isLowStock)
                .sorted(Comparator.comparing(product -> Maps.string(product, "name").toLowerCase()))
                .toList();
        List<Map<String, Object>> todayAttendance = attendance.list(owner, today, null, 500);
        List<Map<String, Object>> recentSales = allSales.stream().limit(8).toList();
        List<Map<String, Object>> recentHistory = stockHistory.list(owner, null, 8);

        double stockValue = activeProducts.stream()
                .mapToDouble(product -> Maps.number(product, "quantity") * Maps.number(product, "purchasePrice"))
                .sum();
        double retailValue = activeProducts.stream()
                .mapToDouble(product -> Maps.number(product, "quantity") * Maps.number(product, "sellingPrice"))
                .sum();

        Map<String, Object> attendanceCounts = new LinkedHashMap<>();
        attendanceCounts.put("present", todayAttendance.stream().filter(record -> "Present".equals(Maps.string(record, "status"))).count());
        attendanceCounts.put("absent", todayAttendance.stream().filter(record -> "Absent".equals(Maps.string(record, "status"))).count());
        attendanceCounts.put("halfDay", todayAttendance.stream().filter(record -> "Half-day".equals(Maps.string(record, "status"))).count());

        List<Map<String, Object>> trend = new ArrayList<>();
        YearMonth currentMonth = YearMonth.now(zone);
        for (int offset = 5; offset >= 0; offset--) {
            YearMonth month = currentMonth.minusMonths(offset);
            String prefix = month.toString();
            double total = allSales.stream()
                    .filter(sale -> Dates.dateKey(Maps.timestamp(sale, "billDate"), zone).startsWith(prefix))
                    .mapToDouble(sale -> Maps.number(sale, "grandTotal"))
                    .sum();
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("label", month.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
            point.put("total", Numbers.round2(total));
            trend.add(point);
        }

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("products", activeProducts.size());
        totals.put("workers", activeWorkers.size());
        totals.put("todaySales", Numbers.round2(todaySales.stream().mapToDouble(sale -> Maps.number(sale, "grandTotal")).sum()));
        totals.put("todaySaleCount", todaySales.size());
        totals.put("monthSales", Numbers.round2(monthSales.stream().mapToDouble(sale -> Maps.number(sale, "grandTotal")).sum()));
        totals.put("monthSaleCount", monthSales.size());
        totals.put("pendingAmount", Numbers.round2(pending.stream().mapToDouble(sale -> Maps.number(sale, "balanceDue")).sum()));
        totals.put("pendingCount", pending.size());
        totals.put("stockValue", Numbers.round2(stockValue));
        totals.put("retailValue", Numbers.round2(retailValue));
        totals.put("lowStockCount", lowStock.size());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("generatedAt", Timestamp.now());
        result.put("products", activeProducts);
        result.put("workers", activeWorkers);
        result.put("sales", allSales);
        result.put("todaysSales", todaySales);
        result.put("monthSales", monthSales);
        result.put("pending", pending);
        result.put("recentSales", recentSales);
        result.put("recentInvoices", recentSales);
        result.put("lowStock", lowStock);
        result.put("stockHistory", recentHistory);
        result.put("attendance", todayAttendance);
        result.put("attendanceCounts", attendanceCounts);
        result.put("trend", trend);
        result.put("totals", totals);
        return result;
    }

    public List<Map<String, Object>> recentSales(AuthenticatedOwner owner, int limit) {
        return sales.list(owner, Math.max(1, Math.min(limit, 50)));
    }

    public List<Map<String, Object>> lowStock(AuthenticatedOwner owner, int limit) {
        return products.list(owner, false, 1000).stream()
                .filter(NotificationService::isLowStock)
                .sorted(Comparator.comparing(product -> Maps.string(product, "name").toLowerCase()))
                .limit(Math.max(1, Math.min(limit, 200)))
                .toList();
    }
}
