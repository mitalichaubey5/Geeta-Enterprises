# Firestore Database Schema

Project: `geeta-enterprises-db551`
Database: `(default)` / `asia-south1`

## Conventions

- The Spring Boot backend is the only writer of business data. The browser uses the REST API for all business data and owner verification; it does not read Firestore directly.
- Every business document has an `ownerId` field equal to the Firebase Auth UID.
- The owner document is `owners/{uid}` with `role: "owner"` and `active: true`.
- Financial records are never deleted. Sales and quotations are cancelled instead.
- Products and workers are archived with `active: false`.
- `stockHistory` is append-only, including opening stock and cancellation movements.
- Server timestamps are used for `createdAt`, `updatedAt`, `readAt`, and similar audit fields.
- A client idempotency key is hashed server-side into a deterministic sale document ID. A retry cannot create a second sale or deduct stock twice.
- Money values are stored as numbers rounded to two decimal places. The backend recalculates all totals and tax.
- Dates that are only calendar days (for example attendance) are stored as `YYYY-MM-DD` strings.
- Invoice/quote dates that need ordering are stored as Firestore `Timestamp` values.

## `owners/{uid}`

Provisioned manually in Firebase Console. The backend reads it for authorisation and returns the verified owner profile through `/api/auth/me`. The client cannot write it.

| Field | Type | Notes |
| --- | --- | --- |
| `name` | string | Display name |
| `role` | string | Must be `owner` |
| `active` | boolean | Must be exactly `true` |
| `createdAt` | timestamp | Optional audit field |

## `settings/{uid}`

Document ID is the owner UID. Created automatically by the app when missing.

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `shopName` | string | Invoice/print branding |
| `tagline` | string | Brand subtitle |
| `address`, `phone`, `email`, `gstin` | string | Shop contact and tax details |
| `logoUrl` | string | Optional HTTP(S) image URL |
| `upiId` | string | Used by QR payment page |
| `invoicePrefix` | string | Example: `GE` |
| `invoiceStartNumber` | number | Minimum invoice sequence |
| `invoiceCounter` | number | Last invoice sequence used |
| `quotationPrefix` | string | Example: `QTN` |
| `quotationCounter` | number | Last quotation sequence used |
| `defaultGstRate` | number | Default percentage |
| `defaultTaxType` | string | `intra` (CGST + SGST) or `inter` (IGST) |
| `currency` | string | Default `INR` |
| `invoiceTerms` | string | Printed footer text |
| `lowStockAlerts` | boolean | Enables low-stock alert creation |
| `createdAt`, `updatedAt` | timestamp | Audit fields |

The counters are only written inside the sale/quotation transaction.

## `products/{productId}`

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `name`, `code`, `description` | string | Product identity |
| `category` | string | `Glass`, `Aluminium`, `Hardware`, or `Other` |
| `unit` | string | `Piece`, `Square Feet`, `Feet`, `Kilogram`, `Sheet`, `Bundle`, `Metre`, or `Other` |
| `quantity` | number | Current stock, never negative |
| `minimumStock` | number | Low-stock threshold |
| `purchasePrice`, `sellingPrice` | number | Cost and selling rate |
| `gstRate` | number | 0–50 percent |
| `hsnCode` | string | Optional HSN/SAC |
| `supplierName`, `supplierPhone` | string | Optional supplier details |
| `isLowStock` | boolean | Maintained by transactions |
| `active` | boolean | Archive flag |
| `createdAt`, `updatedAt` | timestamp | Audit fields |

## `customers/{customerId}`

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `name`, `phone`, `gstin`, `address` | string | Customer snapshot |
| `createdAt`, `updatedAt` | timestamp | Audit fields |

Customers are created or updated after a sale is committed. A failure to update the customer directory does not roll back the financial sale.

## `sales/{saleId}` and `invoices/{saleId}`

Both documents use the same server-derived ID: `sale_` plus a SHA-256 prefix of the owner UID and idempotency key. `invoices` adds `saleId` and `generatedAt`.

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `invoiceNumber` | string | Unique sequence from `settings` |
| `quotationId` | string/null | Source quotation when converted |
| `customer` | map | `{ name, phone, gstin, address }` |
| `items` | array | Line-item maps |
| `subtotal` | number | Gross before discount |
| `itemDiscountTotal` | number | Sum of line discounts |
| `invoiceDiscount` | number | Invoice-level discount applied proportionally |
| `discountTotal` | number | Item plus invoice discounts |
| `taxableAmount` | number | Gross minus all discounts |
| `taxType` | string | `intra` or `inter` for this invoice |
| `gstTotal`, `cgstAmount`, `sgstAmount`, `igstAmount` | number | GST split |
| `grandTotal` | number | Taxable amount plus GST |
| `amountReceived` | number | Payment recorded at billing time |
| `balanceDue`, `changeDue` | number | Calculated payment difference |
| `paymentStatus` | string | `paid`, `partial`, or `pending` |
| `paymentMethod` | string | Cash, UPI, Card, Bank Transfer, Other, or Credit |
| `notes` | string | Optional invoice note |
| `status` | string | `completed` or `cancelled` |
| `stockRestored` | boolean | Set on cancellation |
| `billDate` | timestamp | Invoice date |
| `cancelledAt`, `cancellationReason` | timestamp/string | Cancellation audit |
| `createdAt`, `updatedAt` | timestamp | Audit fields |

### Sale line item

| Field | Type | Notes |
| --- | --- | --- |
| `productId`, `productName`, `productCode` | string | Product snapshot |
| `hsnCode`, `unit` | string | Tax/unit snapshot |
| `quantity`, `rate`, `discount`, `gstRate` | number | Billing inputs |
| `gross`, `taxableBeforeInvoiceDiscount` | number | Gross and line taxable before invoice discount |
| `invoiceDiscountShare` | number | Allocated share of the invoice-level discount |
| `taxable`, `gstAmount`, `total` | number | Calculated amounts after all discounts |

## `quotations/{quotationId}`

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `quotationNumber` | string | Sequential quotation number |
| `customer`, `items` | map/array | Same shape as sale customer/items |
| `subtotal`, `discountTotal`, `taxableAmount`, `gstTotal`, `grandTotal` | number | Totals |
| `notes`, `validUntil` | string | Customer terms and validity |
| `status` | string | `draft`, `sent`, `accepted`, `rejected`, `cancelled`, or `converted` |
| `statusHistory` | array | `{ status, at, reason?, saleId?, saleNumber? }` |
| `convertedSaleId`, `convertedAt` | string/timestamp | Conversion audit |
| `cancellationReason`, `cancelledAt` | string/timestamp | Cancellation audit |
| `createdAt`, `updatedAt` | timestamp | Audit fields |

Conversion is performed inside the same transaction that creates the sale. A quotation cannot be converted twice.

## `workers/{workerId}`

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `name`, `phone`, `joiningDate`, `notes` | string | Worker details |
| `active` | boolean | Archive flag |
| `createdAt`, `updatedAt` | timestamp | Audit fields |

No salary, wage, or payroll calculation is stored by this application.

## `attendance/{workerId_YYYY-MM-DD}`

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `workerId` | string | Worker document ID |
| `date` | string | `YYYY-MM-DD` |
| `status` | string | `Present`, `Absent`, or `Half-day` |
| `note` | string | Optional note |
| `createdAt`, `updatedAt` | timestamp | Audit fields |

The deterministic document ID prevents duplicate records for the same worker and date.

## `stockHistory/{historyId}`

Append-only.

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `productId`, `productName` | string | Product snapshot |
| `type` | string | `opening`, `sale`, `cancellation`, `purchase`, `adjustment`, `return`, or `damage` |
| `quantityChange` | number | Positive or negative |
| `previousQuantity`, `newQuantity` | number | Stock audit |
| `reason` | string | Human-readable reason |
| `referenceId`, `referenceType` | string | Sale, product, or adjustment reference |
| `createdAt` | timestamp | Movement time |

## `notifications/{notificationId}`

Low-stock alerts use the deterministic ID `lowstock_{productId}` so they cannot duplicate.

| Field | Type | Notes |
| --- | --- | --- |
| `ownerId` | string | Owner UID |
| `type` | string | Currently `low-stock` |
| `severity` | string | `warning` or `danger` |
| `title`, `message` | string | Display text |
| `productId` | string | Related product |
| `dedupeKey` | string | `lowstock_{productId}` |
| `read` | boolean | Read state |
| `readAt`, `resolvedAt` | timestamp | Audit fields |
| `createdAt` | timestamp | Creation time |

## Recommended Composite Indexes

Defined in `firestore.indexes.json`:

- `products`: `ownerId + active + name`
- `products`: `ownerId + active + isLowStock`
- `products`: `ownerId + category + name`
- `customers`: `ownerId + phone`
- `customers`: `ownerId + name`
- `sales`: `ownerId + billDate`
- `sales`: `ownerId + status + billDate`
- `sales`: `ownerId + status + balanceDue`
- `invoices`: `ownerId + billDate`
- `quotations`: `ownerId + createdAt`
- `quotations`: `ownerId + status + createdAt`
- `workers`: `ownerId + active + name`
- `attendance`: `ownerId + date`
- `attendance`: `ownerId + workerId + date`
- `stockHistory`: `ownerId + createdAt`
- `stockHistory`: `ownerId + productId + createdAt`
- `notifications`: `ownerId + read + createdAt`
- `notifications`: `ownerId + createdAt`

Current queries use owner-scoped limits and may run before every index is deployed. Deploying the indexes is still recommended before the data grows.
