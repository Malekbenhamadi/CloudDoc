
# CloudDoc — Technical Design Document

**Project:** CloudDoc
**Document version:** 0.1
**Status:** Initial design
**Architecture:** Microservices, event-driven
**Primary technologies:** Java 21, Spring Boot, PostgreSQL, AWS, Terraform

---

# 1. Introduction

## 1.1 Purpose

CloudDoc is a cloud-native document processing platform designed to automate the extraction, validation, and categorization of financial information from invoices and receipts.

The platform allows businesses to upload financial documents and automatically extract relevant information using Amazon Textract. Amazon Bedrock enriches the extracted information by categorizing expenses, normalizing vendor names, and generating summaries.

The system also provides financial validation mechanisms and a human review workflow to ensure data accuracy.

## 1.2 Objectives

The main objectives are to:

- Automate invoice and receipt data extraction.
- Reduce manual data entry and processing time.
- Use AI to categorize expenses and enrich extracted information.
- Validate financial information before accepting processing results.
- Provide a human review workflow for uncertain or invalid results.
- Offer a secure, scalable, and maintainable cloud-based platform.

## 1.3 Scope

The initial version supports:

- English-language invoices and receipts.
- PDF, PNG, and JPEG documents.
- Multiple companies and users.
- Role-based access control.
- Automated extraction using Amazon Textract.
- AI enrichment using Amazon Bedrock.
- Financial validation and human review.
- Basic expense analytics.

The initial version does not include accounting software integrations, multilingual document processing, or automatic payment processing.

---

# 2. System Requirements

## 2.1 Functional Requirements

### FR-01 — Authentication and User Management

The system must allow users to:

- Register and authenticate.
- Create or join a company workspace.
- Invite other users.
- Manage user profiles.
- Assign roles and permissions.

The initial roles are:

| Role          | Responsibilities                                   |
| ------------- | -------------------------------------------------- |
| Company Admin | Manage company settings, users, and documents      |
| Employee      | Upload and view authorized documents               |
| Reviewer      | Review, correct, approve, or reject extracted data |

Authentication and authorization will be implemented using Spring Security and JWT.

### FR-02 — Document Management

Users must be able to:

- Upload invoices and receipts.
- View their company's uploaded documents.
- Filter documents by date, vendor, status, and type.
- Download original documents.
- Delete documents according to retention policies.

Supported formats: PDF, PNG, JPEG.

Each document must have associated metadata:

- Document ID
- Company ID
- Original filename
- File size
- MIME type
- S3 object key
- Upload timestamp
- Processing status

Documents will be stored in Amazon S3 rather than directly in PostgreSQL.

### FR-03 — Automatic Data Extraction

The system must extract financial information from uploaded documents.

Expected fields include:

- Vendor name
- Invoice or receipt number
- Invoice date
- Due date, when available
- Currency
- Subtotal
- Tax amount
- Total amount
- Payment terms
- Line items

Amazon Textract's `AnalyzeExpense` operation will be used for invoice and receipt analysis.

Extraction results must retain confidence information where available.

### FR-04 — AI Enrichment

The system will use Amazon Bedrock to enrich extracted information.

Expected capabilities:

- Expense categorization.
- Vendor name normalization.
- Document summaries.
- Identification of potentially unusual expense descriptions.
- Structured JSON output for downstream processing.

**Important data-integrity rule:** Bedrock must not be treated as the source of financial truth. Financial values originate from Textract and must be validated by deterministic backend logic. AI-generated suggestions must not silently overwrite extracted amounts or dates.

### FR-05 — Financial Validation

The system must validate extracted financial information.

Examples:

- Check whether subtotal plus tax is consistent with the total.
- Verify that required fields are present.
- Check currency consistency.
- Identify invalid or suspicious dates.
- Detect possible duplicate invoices.
- Evaluate extraction confidence thresholds.

Documents will receive one of the following validation outcomes:

| Status          | Meaning                          |
| --------------- | -------------------------------- |
| VALID           | Required checks passed           |
| REVIEW_REQUIRED | Manual verification is necessary |
| INVALID         | Validation failed                |

Validation must never silently modify financial values.

### FR-06 — Human Review

Authorized reviewers must be able to:

- View the original document alongside extracted information.
- Correct extracted fields.
- Approve or reject processing results.
- Provide a reason for rejection or correction.
- Consult the document's review history.

All manual modifications must be recorded in an audit history.

### FR-07 — Processing Status and Notifications

Users must be able to track document processing.

Possible statuses:

`UPLOADED`, `QUEUED`, `PROCESSING`, `ENRICHING`, `VALIDATING`, `COMPLETED`, `FAILED`, `REVIEW_REQUIRED`, `REJECTED`.

The system will initially provide in-app status information. Email notifications can be added as a subsequent capability.

### FR-08 — Dashboard and Analytics

The platform must provide basic company-level analytics, including:

- Total uploaded documents.
- Successfully processed documents.
- Documents requiring review.
- Failed processing jobs.
- Total recorded expenses.
- Expenses by category.
- Monthly expense trends.
- Average processing time.

---

## 2.2 Non-Functional Requirements

| Requirement     | Description                                                                  |
| --------------- | ---------------------------------------------------------------------------- |
| Scalability     | Processing workers must scale independently from API services.               |
| Availability    | Core services should remain available during temporary processing failures.  |
| Security        | Financial documents and extracted information must be protected.             |
| Reliability     | Failed processing operations must support retries and recovery.              |
| Data integrity  | Financial values must be validated before being accepted.                    |
| Maintainability | Services should have clear responsibilities and independent code boundaries. |
| Observability   | Application logs, metrics, and processing failures must be monitored.        |
| Cost efficiency | Infrastructure and AI usage must be monitored and controlled.                |

---

# 3. System Architecture

## 3.1 Architectural Style

CloudDoc will follow a microservices architecture combined with event-driven communication.

Each microservice will own a specific business responsibility and expose APIs or consume events as required.

The architecture separates synchronous user-facing operations from asynchronous document processing.

This is important because invoice extraction and AI enrichment can take significantly longer than normal API requests.

## 3.2 High-Level Architecture

The main components are:

1. Frontend application.
2. Application Load Balancer.
3. Identity Service.
4. Document Service.
5. Processing Service.
6. Enrichment Service.
7. Review and Notification Service.
8. Amazon S3.
9. Amazon SQS and SNS.
10. Amazon Textract.
11. Amazon Bedrock.
12. Amazon RDS for PostgreSQL.

### Main processing flow

1. A user authenticates and requests a document upload.
2. The Document Service generates a presigned S3 upload URL.
3. The frontend uploads the document directly to S3.
4. An S3 object-created event initiates asynchronous processing.
5. The Processing Service receives the event through SQS.
6. The Processing Service starts Textract expense analysis.
7. Textract publishes completion notifications through SNS.
8. A notification is delivered to an SQS queue.
9. The Processing Service retrieves the extraction results.
10. The Processing Service validates the extracted financial data and writes an enrichment request to its outbox.
11. The Enrichment Service asynchronously uses Bedrock to categorize and summarize the expense.
12. The Enrichment Service publishes its outcome; Processing Service records the outcome and final processing status.
13. The user can inspect the extraction, review state, and separate enrichment suggestion through the APIs.

## 3.3 Architecture Diagram

```mermaid
flowchart TD
    U[User] --> FE[Frontend]
    FE --> ALB[Application Load Balancer]
    ALB --> ID[Identity Service]
    ALB --> DOC[Document Service]
    ALB --> REV[Review Service]

    DOC --> S3[(Amazon S3)]
    S3 --> Q1[SQS Processing Queue]

    Q1 --> PROC[Processing Service]
    PROC --> TEX[Amazon Textract]

    TEX --> SNS[Amazon SNS]
    SNS --> Q2[SQS Completion Queue]
    Q2 --> PROC

    PROC --> ENR[Enrichment Service]
    ENR --> BED[Amazon Bedrock]

    PROC --> VAL[Financial Validation]
    VAL --> REV

    ID --> DB[(PostgreSQL)]
    DOC --> DB
    PROC --> DB
    ENR --> DB
    REV --> DB
```

*Note: This is a logical overview. The final deployment design will define the exact database ownership boundaries and communication contracts.*

## 3.4 Communication Patterns

Two communication patterns will be used.

**Synchronous communication — REST**

Used for operations that require an immediate response:

- Authentication.
- Creating upload requests.
- Retrieving document metadata.
- Viewing processing results.
- Submitting review decisions.

**Asynchronous communication — SQS/SNS**

Used for long-running operations:

- Document processing.
- Textract completion notifications.
- AI enrichment jobs.
- Retry and failure handling.
- Notifications.

The API must not keep a user request open while Textract or Bedrock processes a document.

---

# 4. Microservices Design

The initial architecture contains five business services.

## 4.1 Identity Service

**Responsibility:** Authentication, user management, company workspaces, and authorization.

Main capabilities:

- User registration and login.
- JWT generation and validation.
- Company creation.
- User invitations and memberships.
- Role management.
- Access control.

**Technology:** Java 21, Spring Boot, Spring Security, PostgreSQL.

## 4.2 Document Service

**Responsibility:** Document metadata and file management.

Main capabilities:

- Generate presigned upload URLs.
- Register uploaded documents.
- Retrieve document metadata.
- Generate download URLs.
- List and filter documents.
- Enforce company-level access restrictions.

**Technology:** Java 21, Spring Boot, PostgreSQL, Amazon S3.

## 4.3 Processing Service

**Responsibility:** Coordinate the document processing lifecycle.

Main capabilities:

- Consume document upload events.
- Create processing jobs.
- Start Textract analysis.
- Receive Textract completion notifications.
- Retrieve extraction results.
- Trigger enrichment.
- Manage processing statuses.
- Handle retries and failed jobs.

**Technology:** Java 21, Spring Boot, Amazon SQS, SNS, Textract, PostgreSQL.

The Processing Service must be designed for asynchronous execution. It must not keep an ECS task waiting for a long-running Textract operation.

## 4.4 Enrichment Service

**Responsibility:** AI-based enrichment of extracted financial information.

Main capabilities:

- Expense categorization.
- Vendor normalization.
- Document summarization.
- Structured AI responses.
- Output validation.

**Technology:** Java 21, Spring Boot, Amazon Bedrock, PostgreSQL.

The service must return structured data that the backend can validate. It must not independently modify the source extraction.

## 4.5 Review and Notification Service

**Responsibility:** Human verification, review history, and user notifications.

Main capabilities:

- Retrieve documents requiring review.
- Submit corrections.
- Approve or reject results.
- Maintain audit history.
- Notify users about important processing events.

**Technology:** Java 21, Spring Boot, PostgreSQL, Amazon SQS.

## 4.6 Service Boundaries and Data Ownership

Each service owns its business data.

A service must not directly modify another service's database tables. Cross-service operations must use APIs or asynchronous events.

For the initial deployment, the services may share one Amazon RDS PostgreSQL instance while using separate databases or schemas, credentials, and migration ownership.

This reduces initial infrastructure costs without removing logical data ownership boundaries.

---

# 5. Data Architecture

## 5.1 Main Entities

The initial data model includes the following entities:

| Entity            | Responsibility                                  |
| ----------------- | ----------------------------------------------- |
| COMPANY           | Company workspace information                   |
| USER              | User accounts                                   |
| MEMBERSHIP        | User-to-company relationships and roles         |
| DOCUMENT          | Document metadata and S3 reference              |
| PROCESSING_JOB    | Processing job status and execution information |
| EXTRACTION_RESULT | Data extracted by Textract                      |
| AI_ENRICHMENT     | Bedrock-generated categories and enrichment     |
| REVIEW            | Human corrections and approval decisions        |
| AUDIT_EVENT       | Historical record of important actions          |

## 5.2 Relationships

```mermaid
erDiagram
    COMPANY ||--o{ MEMBERSHIP : has
    USER ||--o{ MEMBERSHIP : belongs_to
    COMPANY ||--o{ DOCUMENT : owns
    DOCUMENT ||--o{ PROCESSING_JOB : has
    DOCUMENT ||--o| EXTRACTION_RESULT : produces
    DOCUMENT ||--o| AI_ENRICHMENT : receives
    DOCUMENT ||--o{ REVIEW : requires
    DOCUMENT ||--o{ AUDIT_EVENT : records
```

## 5.3 Document Entity

The Document entity represents an uploaded invoice or receipt.

Proposed fields:

| Field         | Type      | Description                |
| ------------- | --------- | -------------------------- |
| id            | UUID      | Unique document identifier |
| company_id    | UUID      | Owning company             |
| filename      | VARCHAR   | Original filename          |
| mime_type     | VARCHAR   | Document content type      |
| file_size     | BIGINT    | File size in bytes         |
| s3_key        | VARCHAR   | S3 object identifier       |
| document_type | VARCHAR   | Invoice or receipt         |
| status        | VARCHAR   | Current processing status  |
| uploaded_at   | TIMESTAMP | Upload timestamp           |

## 5.4 Extraction Results

Extraction results must preserve the original Textract response or a traceable representation of it.

Normalized fields will include:

- Vendor information.
- Invoice or receipt identifiers.
- Dates.
- Currency.
- Financial totals.
- Tax information.
- Line items.
- Confidence information.

Raw extraction data should be retained to support debugging and future improvements.

## 5.5 Data Integrity

Financial data must remain traceable throughout processing.

The platform must distinguish between:

1. Original extracted values.
2. AI-generated enrichment.
3. Backend validation results.
4. Human corrections.

This separation prevents AI-generated suggestions or manual corrections from being confused with the original extracted information.

---

# 6. Design Principles and Initial Constraints

The following principles guide the implementation:

- Prefer asynchronous processing for long-running operations.
- Keep service responsibilities clearly separated.
- Use S3 for document storage and PostgreSQL for structured application data.
- Use Textract for financial extraction and Bedrock for enrichment.
- Keep financial validation deterministic.
- Make event consumers idempotent.
- Enforce company-level tenant isolation.
- Avoid unnecessary infrastructure complexity.

The initial implementation will use ECS Fargate rather than Kubernetes and SQS/SNS rather than Kafka.

---

# 7. Implementation Status

This document describes the intended architecture. The following status labels should be used as development progresses:

| Status      | Meaning                     |
| ----------- | --------------------------- |
| Proposed    | Under consideration         |
| Accepted    | Architectural decision made |
| Implemented | Implemented and verified    |
| Deferred    | Intentionally postponed     |
| Rejected    | Evaluated but not selected  |

At the time of this document's creation, the architecture is an initial design baseline. Implementation and verification remain separate activities.

## 7.1 Identity Service — Initial Implementation

The Identity Service now supports:

- `POST /api/v1/auth/register` — create a user, company, and initial `COMPANY_ADMIN` membership.
- `POST /api/v1/auth/login` — authenticate with email and password.
- `GET /api/v1/users/me` — return the authenticated user's profile and company memberships.

Passwords are hashed with BCrypt. Access tokens are signed RS256 JWTs with a 15-minute lifetime and include the user's company membership roles. `GET /.well-known/jwks.json` publishes the public verification key; the private key must remain available only to the Identity Service. Configure `JWT_PRIVATE_KEY_BASE64` and `JWT_PUBLIC_KEY_BASE64` with the Base64-encoded PKCS#8 private key and X.509 public key, and optionally set `JWT_KEY_ID`. Use a secret manager for deployed environments; never commit key material. Flyway creates the Identity Service's `users`, `companies`, and `memberships` tables.

Run the Identity Service tests with `mvn -pl services/identity-service test`. To start it locally, configure `DB_USERNAME`, `DB_PASSWORD`, `JWT_PRIVATE_KEY_BASE64`, and `JWT_PUBLIC_KEY_BASE64` in the environment first. Company invitations, password recovery, email verification, and profile editing are not implemented yet.

The Document Service validates bearer tokens with the Identity Service's published JWKS and expected issuer. Configure `IDENTITY_JWKS_URI` and `IDENTITY_JWT_ISSUER` if the defaults are not appropriate for the deployment; it does not need the signing private key. Run all service tests with `mvn test`.

## 7.2 Document Metadata API — Initial Implementation

The Document Service supports these company-scoped endpoints:

- `POST /api/v1/companies/{companyId}/documents` — register metadata; `COMPANY_ADMIN` and `EMPLOYEE` memberships may create records.
- `GET /api/v1/companies/{companyId}/documents` — list that company's records; any company member may view them. Optional `from` and `to` ISO dates filter the inclusive UTC creation-date range; `status` and `type` filter by document status and type. `from` must not be after `to`.
- `GET /api/v1/companies/{companyId}/documents/{documentId}` — retrieve one record, scoped to the requested company.
- `GET /api/v1/companies/{companyId}/documents/{documentId}/download` — return a no-store response containing a 10-minute presigned download URL. The document must be `UPLOADED`.
- `DELETE /api/v1/companies/{companyId}/documents/{documentId}` — permanently delete the S3 object and Document Service metadata; only `COMPANY_ADMIN` may delete. An unexpired upload URL prevents deletion of a `REGISTERED` document and returns `409`. Deletion does not cascade to Processing or Enrichment Service records or review history.

Vendor filtering is not included in the Document Service list yet because vendor names are owned by Processing Service extraction results; it needs a cross-service search contract. Current list filters are date, document status, and document type.

The request contains `originalFilename`, `mimeType` (`application/pdf`, `image/png`, or `image/jpeg`), positive `fileSize`, and `documentType` (`INVOICE` or `RECEIPT`). Creating a record returns a presigned S3 `uploadUrl`, its `expiresAt` timestamp, and the `requiredHeaders` that must accompany the upload. The record starts as `REGISTERED`.

To upload a document:

1. Send the file bytes to the returned `uploadUrl` with HTTP `PUT`, using the returned `requiredHeaders` and the matching file content type and size. Do not send the file through the Document Service.
2. After S3 accepts the `PUT`, call `POST /api/v1/companies/{companyId}/documents/{documentId}/complete-upload` with the same bearer token. The service checks the object in S3 and changes the status to `UPLOADED` only if its size and content type match the registered metadata. A missing object returns `409`; a mismatch returns `422` and the stored object is deleted. Repeating completion for an already uploaded document is safe.

The upload URL expires after 10 minutes. Configure `AWS_REGION` and `S3_BUCKET` for the Document Service, and provide AWS credentials through the AWS SDK's default credential provider chain (for example, an IAM role in AWS). The service identity needs `s3:PutObject` to authorize presigned uploads, `s3:GetObject` to verify uploads and authorize downloads, and `s3:DeleteObject` to remove mismatched objects. Permanent deletion also requires `s3:ListBucketVersions` on the bucket and `s3:DeleteObjectVersion` on document objects so versioned buckets do not retain old copies. Configure the bucket's CORS policy to allow browser `PUT` requests from the frontend origin and the headers returned in `requiredHeaders`. Test-mode runs use an in-memory storage fake and do not require AWS credentials or a bucket.

Company membership and role are checked from the signed JWT membership claims. The current access token lifetime is 15 minutes, so membership changes may take up to that long to affect already-issued tokens.

## 7.3 Java Microservice Package Structure

All Java microservices use the same layer-oriented packages beneath their service base package:

| Package | Responsibility |
| --- | --- |
| `controllers` | HTTP endpoints and transport-level request handling |
| `dto` | API request and response types |
| `services` | Business operations and workflows |
| `repositories` | Persistence access |
| `entities` | Persisted entities and related domain types |
| `handlers` | Centralized request or exception handling |
| `exceptions` | Application-specific exception types |
| `config` | Framework, security, and infrastructure configuration |

Keep infrastructure adapters in focused packages when needed, such as `storage` for object storage. Add packages such as `messaging` or `clients` when those integrations are introduced. Create `handlers` and `exceptions` packages when the service has classes for them rather than adding empty placeholder directories. New microservices should follow this same layout.

## 7.4 Asynchronous Processing Intake

When `POST /api/v1/companies/{companyId}/documents/{documentId}/complete-upload` verifies an uploaded object, the Document Service marks it `UPLOADED` and writes a `DOCUMENT_UPLOADED` event to its database outbox in the same transaction. The outbox publisher sends pending events to the SQS queue configured by `DOCUMENT_UPLOADED_QUEUE_URL`. Failed sends are retained and retried with exponential backoff; delivery is at least once, so consumers must remain idempotent.

The Processing Service polls that queue, validates the event type, and creates a `QUEUED` processing job in its own database. Event ID and document ID uniqueness prevent duplicate jobs. A message is deleted from SQS only after the job transaction succeeds. Configure a standard SQS queue with a redrive policy and dead-letter queue for messages that repeatedly fail. Processing jobs are owned by the Processing Service; it does not update the Document Service's status.

Both services require `AWS_REGION`, `DOCUMENT_UPLOADED_QUEUE_URL`, and their own database settings (`DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`). The runtime AWS role needs SQS send permission for the Document Service and receive/delete permissions for the Processing Service. Run the full module tests with `mvn test`; the queue publisher and consumer are replaced by test doubles, so AWS credentials are not required for tests.

## 7.5 Textract Submission

The Processing Service dispatches due `QUEUED` jobs to Textract with `StartExpenseAnalysis`, using the document's S3 bucket and object key. It uses the processing-job ID as Textract's client request token so retries of the same start request are idempotent, then stores the Textract job ID and sets the Textract submission status to `SUBMITTED`. Failed starts remain queued and are retried with exponential backoff.

Set `S3_BUCKET`, `TEXTRACT_COMPLETION_TOPIC_ARN`, `TEXTRACT_NOTIFICATION_ROLE_ARN`, and `TEXTRACT_COMPLETION_QUEUE_URL` for the Processing Service. Create an SNS topic in the same AWS Region as Textract, subscribe the completion SQS queue, and grant the queue policy permission for that topic to publish. The Processing Service role needs `textract:StartExpenseAnalysis`, `textract:GetExpenseAnalysis`, SQS receive/delete permissions on both queues, and access for Textract to read the source S3 object. The Textract notification role must allow Textract to publish to the configured SNS topic.

## 7.6 Textract Completion and Result Persistence

The Processing Service reads SNS-wrapped completion notifications from the configured SQS queue, validates the Textract job and API status, and retrieves all pages from `GetExpenseAnalysis`. It stores a traceable JSON snapshot of summary fields, line items, confidence/currency data, and Textract blocks, along with the model version, page count, and document/company/job identifiers. Result persistence and the job's Textract result status are committed together; duplicate notifications are acknowledged without creating duplicate results. Failed analyses store a failure status and message without creating an extraction result. Successful, partial-success, and failed terminal result statuses are tracked separately from the processing job's existing `QUEUED` status.

Configure redrive/DLQ behavior on the completion queue. Textract completion messages may be redelivered; processing is idempotent. Textract result retrieval is limited to the result-availability period documented by AWS, so keep the persisted snapshot as the durable record. Automated tests use fake Textract and SQS boundaries and require no AWS credentials.

## 7.7 Deterministic Financial Validation

Each persisted successful or partial Textract result is validated without changing the extracted financial values. The default confidence threshold is 80% and can be set with `EXTRACTION_CONFIDENCE_THRESHOLD` (0–100). Vendor, invoice date, currency, and total are required; invoice number is optional. Supported invoice date formats include ISO dates, common numeric month/day or day/month dates, and abbreviated month names. Future dates are not rejected solely for being in the future.

Validation checks confidence, supported ISO currency codes and currency consistency, parseable monetary values, and whether subtotal plus tax agrees with total within one minor unit for that currency (for example, 0.01 USD or 1 JPY). It flags a possible duplicate when the same company already has an invoice with the same vendor and invoice number; when an invoice number is missing, it compares vendor, date, total, and currency. Missing fields, low confidence, arithmetic discrepancies, and possible duplicates produce `REVIEW_REQUIRED`; unparseable dates/amounts and unsupported currencies produce `INVALID`. Other data is `VALID`. A reviewer can approve a `REVIEW_REQUIRED` result after checking it; an `INVALID` result must be corrected first.

## 7.8 Secured Result and Review APIs

The Processing Service verifies RS256 access tokens against the Identity Service JWKS and configured issuer, using `IDENTITY_JWKS_URI` and `IDENTITY_JWT_ISSUER` (defaults match Document Service). Every API request is scoped to a company membership in the token. Company members can read the original Textract snapshot, current corrected result, validation issues, and review history. Only `COMPANY_ADMIN` and `REVIEWER` members can correct fields or approve/reject; `EMPLOYEE` members are read-only.

Endpoints:

- `GET /api/v1/companies/{companyId}/documents/{documentId}/processing-result`
- `PATCH /api/v1/companies/{companyId}/documents/{documentId}/processing-result/corrections`
- `POST /api/v1/companies/{companyId}/documents/{documentId}/processing-result/review`
- `GET /api/v1/companies/{companyId}/documents/{documentId}/processing-result/review-history`

Corrections identify an expense document by `expenseIndex` and a field by Textract `fieldType`; line-item corrections also include `lineItemGroupIndex` and `lineItemIndex`. A correction request accepts up to 50 fields and must include a reason. The API preserves the original Textract snapshot, updates only the current result, re-runs deterministic validation, and atomically records the before/after snapshots and actor in the audit history. Review decisions require a reason and are final; subsequent correction or decision attempts return a conflict.

Example correction request:

```json
{
  "corrections": [
    {
      "expenseIndex": 1,
      "fieldType": "TOTAL",
      "value": "125.00",
      "currencyCode": "USD"
    }
  ],
  "reason": "Verified against the original invoice"
}
```

Example decision request:

```json
{
  "action": "APPROVE",
  "reason": "Reviewed against the original invoice"
}
```

## 7.9 Processing Status and Notifications

Document upload status remains owned by Document Service. Once Processing Service accepts the upload event, it exposes the processing lifecycle through:

- `GET /api/v1/companies/{companyId}/documents/{documentId}/processing-status`

The endpoint is authenticated and company-scoped, and returns the processing status, enrichment status, Textract submission/result statuses, validation/review outcomes when available, the latest error, and the last status update time. Processing lifecycle values are `QUEUED`, `PROCESSING`, `VALIDATING`, `ENRICHING`, `COMPLETED`, `REVIEW_REQUIRED`, `FAILED`, and `REJECTED`. Enrichment status is independently `NOT_STARTED`, `PENDING`, `COMPLETED`, or `FAILED`. After validation the job remains `ENRICHING` until an enrichment outcome arrives. Enrichment failure is non-blocking: the job still becomes `COMPLETED` when validation is valid, or `REVIEW_REQUIRED` otherwise. Reviewer approval completes the job, while rejection marks it `REJECTED`.

Every lifecycle change is written to a transactional outbox with the job update, then published at least once to the SQS queue configured by `PROCESSING_STATUS_QUEUE_URL`. Consumers should deduplicate using the event ID. Configure a dead-letter queue and grant the Processing Service role `sqs:SendMessage` on the status-events queue. The status endpoint provides in-app status information; email delivery is intentionally left for a later phase.

## 7.10 Bedrock Expense Enrichment

After a Textract result is persisted and validated, Processing Service writes an `EXPENSE_ENRICHMENT_REQUESTED` event to its own transactional outbox and enters `ENRICHING`. It publishes the event at least once to the standard SQS queue configured by `EXPENSE_ENRICHMENT_QUEUE_URL`. Configure a redrive policy and dead-letter queue. The event contains the result, processing job, document, and company identifiers plus only the extracted vendor and bounded line-item descriptions; it does not send the original Textract snapshot, dates, currency, totals, or Textract blocks to Bedrock.

The separate Enrichment Service consumes the queue, calls Bedrock Converse with the configured `BEDROCK_MODEL_ID`, validates the response against a fixed expense-category vocabulary and strict JSON shape, then persists category, normalized vendor, and a short summary in its own database. Enrichment records are idempotent by extraction result ID. AI output is a suggestion only: it is never merged into or used to change the Textract snapshot or financial values. The chosen Bedrock model must be enabled for the configured AWS account and Region.

Company members can read an available suggestion from:

- `GET /api/v1/companies/{companyId}/documents/{documentId}/enrichment`

The endpoint verifies the same RS256 issuer/JWKS settings and company-membership claim as the other services. It returns the terminal enrichment state and any suggestion after the model succeeds or reaches its retry limit. Once that outcome is persisted, Enrichment Service writes an `EXPENSE_ENRICHMENT_STATUS_CHANGED` event to a transactional outbox and publishes it at least once to `PROCESSING_ENRICHMENT_STATUS_QUEUE_URL`. Processing Service consumes the event idempotently and updates the processing lifecycle and `enrichmentStatus`. Configure this second queue with a dead-letter queue as well.

Set `EXPENSE_ENRICHMENT_QUEUE_URL` and `PROCESSING_ENRICHMENT_STATUS_QUEUE_URL` in both services, plus `BEDROCK_MODEL_ID`, `AWS_REGION`, and the Enrichment Service database settings. Grant the Processing Service role `sqs:SendMessage` on the request queue and receive/delete permissions on the outcome queue. Grant the Enrichment Service role receive/delete permissions on the request queue, `sqs:SendMessage` on the outcome queue, and `bedrock:InvokeModel` for the selected model. `ENRICHMENT_MAX_RECEIVE_COUNT` defaults to 5; configure the request queue redrive policy with the same maximum so the consumer can persist a final `FAILED` outcome. The Enrichment Service listens on port `8084` by default.

## 7.11 Company Dashboard Analytics

Processing Service exposes company-scoped dashboard metrics through `GET /api/v1/companies/{companyId}/analytics`. Optional ISO date query parameters `from` and `to` select an inclusive UTC date window; when omitted, the endpoint defaults to the UTC date 12 months before today through today. An inverted range returns `400`. Company membership is required.

The response includes uploaded processing jobs, jobs currently `COMPLETED`, jobs currently requiring review, failed jobs, recorded expense count, totals by currency, expenses by enrichment category, monthly expense trends, and average processing time in seconds (null if there are no terminal jobs in the window). Amounts are grouped by ISO currency; the service never combines different currencies or applies an exchange rate. Expense totals include only completed valid results or reviewer-approved results, and use the current corrected extraction when one exists. Category totals use the Bedrock category, or `UNCATEGORIZED` when enrichment failed or has no category. Monthly trends are grouped by the month the extraction result was recorded. Average processing time is measured from job creation to its first terminal processing status; active jobs are excluded.
