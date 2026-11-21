package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Repository
public class AttendanceRepository extends FirestoreRepository {

    public AttendanceRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, String date, String month, int max) {
        String selectedDate = date == null ? "" : date.trim();
        String selectedMonth = month == null ? "" : month.trim();
        List<Map<String, Object>> rows;
        if (!selectedDate.isBlank()) {
            rows = listOwnerFiltered(CollectionNames.ATTENDANCE, owner.uid(), Map.of("date", selectedDate), max);
        } else if (!selectedMonth.isBlank()) {
            rows = listOwnerRange(
                    CollectionNames.ATTENDANCE,
                    owner.uid(),
                    "date",
                    selectedMonth + "-01",
                    selectedMonth + "-32",
                    max
            );
        } else {
            rows = listOwnerOrdered(CollectionNames.ATTENDANCE, owner.uid(), "date", true, max);
        }
        return rows.stream()
                .filter(record -> selectedDate.isBlank() || selectedDate.equals(String.valueOf(record.get("date"))))
                .filter(record -> selectedMonth.isBlank() || String.valueOf(record.get("date")).startsWith(selectedMonth + "-"))
                .sorted(Comparator.comparing((Map<String, Object> record) -> String.valueOf(record.get("date"))).reversed()
                        .thenComparing(record -> String.valueOf(record.get("workerId"))))
                .toList();
    }

    public Map<String, Object> require(AuthenticatedOwner owner, String attendanceId) {
        return requireOwned(CollectionNames.ATTENDANCE, attendanceId, owner.uid(), "Attendance record not found.");
    }
}
