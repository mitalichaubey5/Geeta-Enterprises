# Customer phone reservation design

Stage 2A adds atomic, owner-scoped uniqueness for nonblank customer phone numbers. Stage 2B adds unit and Firestore Emulator tests. This document describes the implemented behavior and the work that remains out of scope.

## Reservation-key design

Reservation documents live in a dedicated collection:

```text
customerPhoneKeys/{keyId}
```

The key ID is deterministic and owner-scoped:

```text
cph_<full SHA-256 digest>
```

The hash input is a length-prefixed, domain-separated encoding of:

- the authenticated owner UID;
- the fixed domain separator `geeta.customer.phone.v1`;
- the canonical phone number, digits only.

Raw phone numbers are never stored in document IDs or reservation documents. A phone value such as `+91 98765 43210` is canonicalized to `919876543210` before key generation.

Reservation documents contain:

```json
{
  "ownerId": "...",
  "customerId": "...",
  "schemaVersion": 1,
  "createdAt": "...",
  "updatedAt": "..."
}
```

The existing customer document IDs and customer API contracts are unchanged.

## Transaction behavior

All nonblank-phone customer writes use Firestore transactions through the existing repository transaction helper.

### Create

- Blank phone: customer is created without a reservation.
- Nonblank phone:
  - the deterministic reservation document is read first;
  - if absent, the customer and reservation are created atomically;
  - if present and valid for the same owner and same customer phone, the existing customer is reused without writes;
  - if malformed, orphaned, owned by another owner, or inconsistent, the operation fails closed with a conflict.

Before creating a new customer for a nonblank phone, the repository checks for an existing customer with the same owner and the same normalized phone (digits only). Formatted legacy values such as `+91 98765 43210` match `919876543210`. If a match exists without a reservation, the write fails closed and requires repair. Legacy customer documents are never rewritten by this check.

### Update

The current customer and required reservations are read inside the transaction.

- Phone unchanged: the existing reservation must belong to this customer.
- Phone changed: the new reservation is created and the old reservation is deleted in the same transaction.
- Phone cleared: the old reservation is deleted only if it belongs to this customer.
- Omitted fields are preserved.
- Explicit empty fields clear optional values.
- Missing or mismatched expected reservations fail closed.

All reads occur before writes. Transaction callbacks do not perform external side effects and are safe for Firestore to retry.

### Sale-time upsert

Sale-time customer directory writes use the same reservation mechanism. A reservation conflict after the sale has committed is reported as `customerDirectoryConflict: true` and logged as a safe warning; the sale remains successful. Unrelated customer-directory failures remain best-effort so existing sale behavior is preserved.

## Failure and repair behavior

A conflict indicates one of the following:

- another customer owns the requested phone reservation;
- the reservation points to a missing, foreign, or inconsistent customer;
- the reservation schema version is missing or unsupported;
- a legacy customer exists with the same normalized phone but no reservation.

The application never silently overwrites or deletes another customer's reservation. Repair requires a separate approved workflow. No repair, migration, or cleanup script is implemented here.

## Emulator tests

Emulator tests are named `*EmulatorIT.java` and are excluded from the default test run. They run only under the Maven `emulator` profile and require an explicitly configured local Firestore emulator:

```powershell
# Use a port that is free locally; 18080 is an example.
$env:FIRESTORE_EMULATOR_HOST = "127.0.0.1:18080"
cd backend
.\mvnw.cmd -Demulator test
```

The test JVM can use the project JDK 17 toolchain. The Firebase CLI itself currently requires JDK 21+ to launch the emulator.

The tests:

- refuse to start if `FIRESTORE_EMULATOR_HOST` is unset;
- refuse non-local hosts;
- use the fixed test-only project ID `geeta-emulator-test`;
- rely on `setEmulatorHost`, which avoids application credentials, and never load application credentials;
- clean only emulator collections;
- cover competing creates, owner isolation, competing phone swaps, and conflict rollback.

## Future migration requirements — NOT IMPLEMENTED

No migration or backfill has been performed or implemented.

Before enabling this behavior against production data, an approved migration must:

1. Produce a dry-run report of all customers, including more than 2,000 records.
2. Normalize legacy phone formats to digits only without inventing country codes.
3. Report same-owner duplicate phones for manual resolution.
4. Treat same-phone/different-owner records as independent.
5. Report blank or invalid phone values.
6. Create reservation documents only after conflicts are resolved.
7. Report orphaned or conflicting reservation documents from any partial migration.

No duplicate customer may be silently selected, merged, or deleted.

## Rollback considerations

Reverting the code is safe: earlier code ignores `customerPhoneKeys` documents. If reservation documents must be removed, a separately approved data operation should delete only reservations that can be proven to belong to the rolled-back migration batch. Customer documents must not be deleted or modified for rollback.
