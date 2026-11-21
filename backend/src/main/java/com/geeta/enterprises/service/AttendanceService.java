package com.geeta.enterprises.service;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.dto.AttendanceEntryRequest;
import com.geeta.enterprises.dto.AttendanceRequest;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.exception.ServiceUnavailableException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.AttendanceRepository;
import com.geeta.enterprises.repository.WorkerRepository;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Dates;
import com.geeta.enterprises.util.Maps;
import com.geeta.enterprises.util.Text;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.WriteBatch;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class AttendanceService {

    private final FirebaseAdmin firebase;
    private final AttendanceRepository attendance;
    private final WorkerRepository workers;
    private final ZoneId zone;

    public AttendanceService(
            FirebaseAdmin firebase,
            AttendanceRepository attendance,
            WorkerRepository workers,
            @Value("${app.timezone:Asia/Kolkata}") String timezone
    ) {
        this.firebase = firebase;
        this.attendance = attendance;
        this.workers = workers;
        this.zone = Dates.zone(timezone);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, String date, String month, int max) {
        if (!Text.blank(date) && Dates.parseDate(date) == null) {
            throw new BadRequestException("Attendance date must be YYYY-MM-DD.");
        }
        if (!Text.blank(month) && !month.matches("\\d{4}-\\d{2}")) {
            throw new BadRequestException("Attendance month must be YYYY-MM.");
        }
        return attendance.list(owner, date, month, max);
    }

    public Map<String, Object> save(AuthenticatedOwner owner, AttendanceRequest request) {
        if (Dates.parseDate(request.date()) == null) {
            throw new BadRequestException("Choose a valid attendance date.");
        }
        if (request.date().compareTo(Dates.todayKey(zone)) > 0) {
            throw new BadRequestException("Attendance cannot be saved for a future date.");
        }
        if (request.entries() == null || request.entries().isEmpty()) {
            throw new BadRequestException("Choose attendance for at least one worker.");
        }

        Set<String> seen = new LinkedHashSet<>();
        for (AttendanceEntryRequest entry : request.entries()) {
            if (!seen.add(entry.workerId())) {
                throw new BadRequestException("A worker appears more than once in this attendance sheet.");
            }
            if (!Set.of("Present", "Absent", "Half-day").contains(entry.status())) {
                throw new BadRequestException("Choose a valid attendance status.");
            }
            workers.require(owner, entry.workerId());
        }

        List<Map<String, Object>> existing = attendance.list(owner, request.date(), null, 2000);
        Map<String, String> existingIdByWorker = new HashMap<>();
        existing.forEach(record -> existingIdByWorker.putIfAbsent(Maps.string(record, "workerId"), Maps.string(record, "id")));

        WriteBatch batch = firebase.firestore().batch();
        Timestamp now = Timestamp.now();
        for (AttendanceEntryRequest entry : request.entries()) {
            String id = existingIdByWorker.getOrDefault(entry.workerId(), entry.workerId() + "_" + request.date());
            var ref = firebase.firestore().collection(CollectionNames.ATTENDANCE).document(id);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("ownerId", owner.uid());
            payload.put("workerId", entry.workerId());
            payload.put("date", request.date());
            payload.put("status", entry.status());
            payload.put("note", Text.clean(entry.note(), 300));
            payload.put("updatedAt", now);
            if (!existingIdByWorker.containsKey(entry.workerId())) {
                payload.put("createdAt", now);
            }
            batch.set(ref, payload, SetOptions.merge());
        }

        try {
            batch.commit().get(25, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("The attendance save was interrupted.", exception);
        } catch (Exception exception) {
            throw new ServiceUnavailableException("Attendance could not be saved.", exception);
        }

        return Map.of("saved", request.entries().size(), "date", request.date());
    }

    public Map<String, Object> summary(AuthenticatedOwner owner, String month, int max) {
        String selectedMonth = Text.blank(month) ? Dates.todayKey(zone).substring(0, 7) : month;
        if (!selectedMonth.matches("\\d{4}-\\d{2}")) {
            throw new BadRequestException("Attendance month must be YYYY-MM.");
        }
        List<Map<String, Object>> records = attendance.list(owner, null, selectedMonth, max);
        Map<String, Map<String, Object>> workerMap = new LinkedHashMap<>();
        workers.list(owner, true, 1000).forEach(worker ->
                workerMap.put(Maps.string(worker, "id"), worker)
        );

        Map<String, Map<String, Object>> byWorker = new LinkedHashMap<>();
        int present = 0;
        int absent = 0;
        int halfDay = 0;

        for (Map<String, Object> record : records) {
            String workerId = Maps.string(record, "workerId");
            Map<String, Object> worker = workerMap.get(workerId);
            Map<String, Object> summary = byWorker.computeIfAbsent(workerId, key -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("workerId", key);
                row.put("workerName", worker == null ? "Unknown worker" : Maps.string(worker, "name"));
                row.put("present", 0);
                row.put("absent", 0);
                row.put("halfDay", 0);
                row.put("totalDays", 0);
                return row;
            });

            String status = Maps.string(record, "status");
            if ("Present".equals(status)) {
                present++;
                summary.put("present", Maps.number(summary, "present") + 1);
            } else if ("Absent".equals(status)) {
                absent++;
                summary.put("absent", Maps.number(summary, "absent") + 1);
            } else if ("Half-day".equals(status)) {
                halfDay++;
                summary.put("halfDay", Maps.number(summary, "halfDay") + 1);
            }
            summary.put("totalDays", Maps.number(summary, "totalDays") + 1);
        }

        List<Map<String, Object>> rows = new ArrayList<>(byWorker.values());
        rows.sort(Comparator.comparing(row -> Maps.string(row, "workerName").toLowerCase()));

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("present", present);
        totals.put("absent", absent);
        totals.put("halfDay", halfDay);
        totals.put("records", records.size());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("month", selectedMonth);
        result.put("totals", totals);
        result.put("workers", rows);
        return result;
    }
}
