package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Repository
public class WorkerRepository extends FirestoreRepository {

    public WorkerRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, boolean includeInactive, int max) {
        return listOwner(CollectionNames.WORKERS, owner.uid(), max).stream()
                .filter(worker -> includeInactive || !Boolean.FALSE.equals(worker.get("active")))
                .sorted(Comparator.comparing(worker -> Maps.string(worker, "name").toLowerCase()))
                .toList();
    }

    public Map<String, Object> require(AuthenticatedOwner owner, String workerId) {
        return requireOwned(CollectionNames.WORKERS, workerId, owner.uid(), "Worker not found.");
    }

    public String create(AuthenticatedOwner owner, Map<String, Object> payload) {
        payload.put("ownerId", owner.uid());
        return create(CollectionNames.WORKERS, payload);
    }

    public void update(AuthenticatedOwner owner, String workerId, Map<String, Object> payload) {
        require(owner, workerId);
        update(CollectionNames.WORKERS, workerId, payload);
    }
}
