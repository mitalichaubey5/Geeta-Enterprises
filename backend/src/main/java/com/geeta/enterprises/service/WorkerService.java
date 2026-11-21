package com.geeta.enterprises.service;

import com.geeta.enterprises.dto.WorkerRequest;
import com.geeta.enterprises.exception.BadRequestException;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.repository.WorkerRepository;
import com.geeta.enterprises.util.Dates;
import com.geeta.enterprises.util.Text;
import com.google.cloud.Timestamp;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class WorkerService {

    private final WorkerRepository workers;

    public WorkerService(WorkerRepository workers) {
        this.workers = workers;
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, boolean includeInactive, int max) {
        return workers.list(owner, includeInactive, max);
    }

    public Map<String, Object> create(AuthenticatedOwner owner, WorkerRequest request) {
        String name = Text.clean(request.name(), 120);
        if (name.isBlank()) {
            throw new BadRequestException("Worker name is required.");
        }
        validateDate(request.joiningDate());
        Map<String, Object> payload = payload(request, Map.of());
        payload.put("active", request.active() == null || request.active());
        payload.put("createdAt", Timestamp.now());
        payload.put("updatedAt", Timestamp.now());
        String id = workers.create(owner, payload);
        payload.put("id", id);
        return payload;
    }

    public Map<String, Object> update(AuthenticatedOwner owner, String workerId, WorkerRequest request) {
        Map<String, Object> current = workers.require(owner, workerId);
        String name = Text.clean(request.name() != null ? request.name() : current.get("name"), 120);
        if (name.isBlank()) {
            throw new BadRequestException("Worker name is required.");
        }
        validateDate(request.joiningDate());
        Map<String, Object> payload = payload(request, current);
        if (request.active() != null) {
            payload.put("active", request.active());
        }
        payload.put("updatedAt", Timestamp.now());
        workers.update(owner, workerId, payload);
        current.putAll(payload);
        return current;
    }

    public Map<String, Object> setActive(AuthenticatedOwner owner, String workerId, boolean active) {
        Map<String, Object> current = workers.require(owner, workerId);
        workers.update(owner, workerId, Map.of("active", active, "updatedAt", Timestamp.now()));
        current.put("active", active);
        return current;
    }

    private Map<String, Object> payload(WorkerRequest request, Map<String, Object> current) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", Text.clean(request.name() != null ? request.name() : current.get("name"), 120));
        payload.put("phone", Text.clean(request.phone() != null ? request.phone() : current.get("phone"), 30));
        payload.put("joiningDate", Text.clean(request.joiningDate() != null ? request.joiningDate() : current.get("joiningDate"), 20));
        payload.put("notes", Text.clean(request.notes() != null ? request.notes() : current.get("notes"), 500));
        return payload;
    }

    private void validateDate(String value) {
        if (!Text.blank(value) && Dates.parseDate(value) == null) {
            throw new BadRequestException("Joining date must be YYYY-MM-DD.");
        }
    }
}
