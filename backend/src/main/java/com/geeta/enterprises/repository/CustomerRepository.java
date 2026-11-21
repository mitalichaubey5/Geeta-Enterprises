package com.geeta.enterprises.repository;

import com.geeta.enterprises.config.FirebaseAdmin;
import com.geeta.enterprises.model.AuthenticatedOwner;
import com.geeta.enterprises.util.CollectionNames;
import com.geeta.enterprises.util.Maps;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class CustomerRepository extends FirestoreRepository {

    public CustomerRepository(FirebaseAdmin firebase) {
        super(firebase);
    }

    public List<Map<String, Object>> list(AuthenticatedOwner owner, int max) {
        return listOwner(CollectionNames.CUSTOMERS, owner.uid(), max).stream()
                .sorted(Comparator.comparing(customer -> Maps.string(customer, "name").toLowerCase()))
                .toList();
    }

    public Optional<Map<String, Object>> findByPhone(AuthenticatedOwner owner, String phone) {
        if (phone == null || phone.isBlank()) {
            return Optional.empty();
        }
        return list(owner, 1000).stream()
                .filter(customer -> phone.equals(Maps.string(customer, "phone")))
                .findFirst();
    }

    public String create(AuthenticatedOwner owner, Map<String, Object> payload) {
        payload.put("ownerId", owner.uid());
        return create(CollectionNames.CUSTOMERS, payload);
    }

    public void update(AuthenticatedOwner owner, String customerId, Map<String, Object> payload) {
        requireOwned(CollectionNames.CUSTOMERS, customerId, owner.uid(), "Customer not found.");
        update(CollectionNames.CUSTOMERS, customerId, payload);
    }
}
