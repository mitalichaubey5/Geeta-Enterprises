import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { normalisePhone } from "../../public/js/ui.js";

const read = (path) => readFileSync(new URL(`../../${path}`, import.meta.url), "utf8");

const customersHtml = read("public/customers.html");
const customersJs = read("public/js/customers.js");
const apiJs = read("public/js/api.js");
const uiJs = read("public/js/ui.js");
const layoutJs = read("public/js/layout.js");
const controllerJava = read("backend/src/main/java/com/geeta/enterprises/controller/CustomerController.java");
const serviceJava = read("backend/src/main/java/com/geeta/enterprises/service/CustomerService.java");
const repositoryJava = read("backend/src/main/java/com/geeta/enterprises/repository/CustomerRepository.java");

assert.match(customersHtml, /<title>Customers \| Geeta Enterprises<\/title>/);
assert.match(customersHtml, /<script type="module" src="js\/customers\.js"><\/script>/);

const requiredCustomerTokens = [
    'active: "customers"',
    "api.listCustomersPage({ page, size: PAGE_SIZE })",
    "api.createCustomer(body)",
    "api.updateCustomer(customer.id, body)",
    "normalisePhone",
    "customer-search",
    "data-edit-customer",
    "openCustomerModal",
    'class="table-wrap"',
    "customer-search-hint",
    "customer-count",
    'id="load-more-customers"',
    'id="retry-customers"',
    "hasMore",
    "append: true",
    "const changed = {}",
    "if (value !== original)",
    "body = changed",
    "Customer saved."
];
for (const token of requiredCustomerTokens) {
    assert.ok(customersJs.includes(token), `customers.js is missing: ${token}`);
}

const forbiddenCustomerTokens = [
    "api.delete",
    "deleteCustomer",
    "Delete customer",
    "confirmDialog",
    "table-responsive",
    "Customer added.",
    "Customer updated.",
    "listCustomers(2000)"
];
for (const token of forbiddenCustomerTokens) {
    assert.ok(!customersJs.includes(token), `customers.js must not contain: ${token}`);
}

assert.ok(
    layoutJs.includes('{ key: "customers", label: "Customers", href: "customers.html", icon: "fa-address-book" }'),
    "layout.js must expose the Customers navigation item"
);

assert.ok(
    apiJs.includes("listCustomersPage: ({ page = 0, size = 100 } = {})"),
    "api.js must expose a customer pagination method"
);
assert.ok(
    uiJs.includes('return String(value || "").replace(/\\D/g, "");'),
    "frontend phone canonicalisation must strip every non-digit"
);
assert.equal(normalisePhone("+91 98765-43210"), "919876543210");
assert.equal(normalisePhone("91+98765 43210"), "919876543210");
assert.equal(normalisePhone("abc"), "");

assert.ok(
    repositoryJava.includes('Map.of("phone", normalized)'),
    "CustomerRepository must query customers by owner and normalized phone"
);
assert.ok(
    repositoryJava.includes('normalized.equals(normalisePhone(Maps.string(customer, "phone")))'),
    "CustomerRepository must re-check normalized phone after any query fallback"
);
assert.ok(
    repositoryJava.includes("public Map<String, Object> require(AuthenticatedOwner owner, String customerId)"),
    "CustomerRepository must provide a direct owner-checked lookup"
);
assert.ok(
    !repositoryJava.includes("list(owner, 1000)"),
    "CustomerRepository must not scan up to 1000 records for phone lookup"
);
assert.ok(
    repositoryJava.includes('return phone == null ? "" : phone.replaceAll("\\\\D", "");'),
    "backend phone canonicalisation must strip every non-digit"
);
assert.ok(
    repositoryJava.includes("public PageResponse<Map<String, Object>> page(AuthenticatedOwner owner, int page, int size)"),
    "CustomerRepository must provide real customer pagination"
);
assert.ok(
    repositoryJava.includes('baseQuery.orderBy("name").offset(offset).limit(size)'),
    "customer pagination must use a Firestore page query"
);
assert.ok(
    repositoryJava.includes("count().get().get(20, TimeUnit.SECONDS)"),
    "customer pagination must report the true total"
);
assert.ok(
    repositoryJava.includes("fetchUnorderedPage(baseQuery, offset, size)"),
    "customer pagination must fall back when the name index is unavailable"
);

assert.ok(
    serviceJava.includes("return customers.updateWithReservation(owner, customerId, current -> resolveUpdate(current, request));"),
    "CustomerService.update must use the reservation-aware transactional update"
);
assert.ok(
    repositoryJava.includes('if (current == null || !owner.uid().equals(Maps.string(current, "ownerId"))) {'),
    "CustomerRepository.updateWithReservation must verify ownership inside the transaction"
);
assert.ok(
    repositoryJava.includes("Another customer already uses this phone number."),
    "CustomerRepository must reject a phone number already used by another customer"
);
assert.ok(
    serviceJava.includes("public PageResponse<Map<String, Object>> listPage(AuthenticatedOwner owner, int page, int size)"),
    "CustomerService must expose paginated listing"
);
assert.ok(
    !serviceJava.includes("customers.list(owner, 1000)"),
    "CustomerService.update must not scan up to 1000 records"
);
assert.ok(
    controllerJava.includes("return customers.listPage(owner, page, size);"),
    "CustomerController must serve the paginated customer listing when page is supplied"
);

console.log("Frontend customer directory regression checks passed.");
