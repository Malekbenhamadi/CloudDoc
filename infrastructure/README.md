# CloudDoc AWS Infrastructure

## Architecture

```mermaid
flowchart LR
  User["Browser"] --> CF["CloudFront"]
  CF -->|OAC| S3F["Private frontend S3"]
  CF -->|/api/*| ALB["Public ALB"]
  ALB --> I["Identity ECS"]
  ALB --> D["Document ECS"]
  ALB --> P["Processing ECS"]
  ALB --> E["Enrichment ECS (JWT-authenticated API)"]

  ECS["ECS Fargate tasks"] --> RDS["RDS PostgreSQL Multi-AZ"]
  D --> DOC["Private document S3"]
  DOC -->|ObjectCreated| SQS1["Document processing SQS"]
  SQS1 --> P
  P --> TEX["Textract"]
  TEX --> SNS["SNS completion topic"]
  SNS --> SQS2["Textract completion SQS"]
  SQS2 --> P
  P --> Q3["Expense enrichment SQS"]
  E --> BED["Bedrock"]
```

The infrastructure includes a VPC with two AZs, public subnets for the ALB and optional NAT gateways, private application subnets for ECS, private database subnets for RDS, VPC interface/gateway endpoints, ECR, ECS/Fargate, ALB, CloudFront, WAF, S3, RDS, SQS, SNS, Secrets Manager-managed RDS credentials, KMS, and CloudWatch.

## Application fit and assumptions

- Confirmed Java Spring Boot services and ports: Identity 8081, Document 8082, Processing 8083, Enrichment 8084.
- Confirmed public controllers: identity, document, processing/analytics/review, and the authenticated Enrichment read endpoint. All four services have ALB target groups; Enrichment's endpoint is protected by the service's JWT authentication.
- Dockerfiles now exist for all four Spring Boot services. ECR deployment scripts build and push them to the environment-specific repositories.
- Processing currently combines API and scheduled SQS/worker behavior in one ECS service and image. Terraform uses one ECS service/task definition; it does not invent a separate worker deployment.
- The repository uses `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` for database configuration. RDS is one shared PostgreSQL database with a separate schema and Flyway history table for each service (`clouddoc_identity`, `clouddoc_document`, `clouddoc_processing`, `clouddoc_enrichment`). ECS sets Flyway and Hibernate schema configuration per service.
- The current ECS task definitions use the RDS-managed master secret for all four services. Schema isolation prevents migration-history collisions, but per-service database users and credentials should be implemented before production.
- Enrichment is exposed through an ALB route because the Angular frontend calls its read endpoint directly. The endpoint requires an authenticated JWT. The ECS task remains private and is not directly reachable from the internet.
- RDS master credentials are managed by AWS and stored in AWS Secrets Manager. ECS retrieves the secret at startup. The Terraform configuration does not output secret values.
- No ACM certificate is present in repository configuration. Development may omit `acm_certificate_arn`; the ALB remains HTTP-only and the limitation is explicit. Production must provide an ACM certificate ARN.
- The frontend uses local proxy prefixes during development and `/api` in production. CloudFront forwards `/api/*` to the ALB, where path-based rules route requests to the matching service.
- No domain configuration is included.
- Bedrock model availability and access must be enabled and verified in `aws_region`.
- Application-level idempotency is required because SQS and SNS delivery are at-least-once.

## Directory structure

```text
infrastructure/
  bootstrap/remote-state/
  environments/dev/
  environments/prod/
  modules/
    networking/
    s3/
    alb/
    ecs/
    ecr/      (ECR is included in the ECS module)
    rds/
    messaging/
    waf/
    cloudfront/
    monitoring/
```

## Prerequisites

- Terraform >= 1.6
- AWS CLI configured with the target account and region
- An AWS account permitted to provision the listed resources
- Globally unique S3 bucket names
- A production ACM certificate for the selected region
- Container images for all four ECR repositories
- Bedrock model access in the target region

## Backend bootstrap

Run once before environment initialization:

```powershell
cd infrastructure/bootstrap/remote-state
terraform init
terraform apply -var="state_bucket_name=YOUR-GLOBALLY-UNIQUE-BUCKET"
```

Bootstrap resources should be reviewed before apply. Do not commit state.

Copy `backend.hcl.example` to `backend.hcl`, replace placeholders, then:

```powershell
cd infrastructure/environments/dev
terraform init -backend-config=backend.hcl
terraform fmt -recursive ../../
terraform validate
terraform plan -var-file=terraform.tfvars
```

Use the prod directory and same backend procedure for production.

## Required deployment inputs

- `frontend_bucket_name`: globally unique private frontend artifact bucket.
- `documents_bucket_name`: globally unique private document bucket.
- `acm_certificate_arn`: optional in dev; required by production security policy.
- `bedrock_model_id`: verify regional availability.
- `image_tags`: deployment tags for the four ECR repositories.

No passwords or secret values should be placed in tfvars.

## Identity JWT signing keys

Terraform creates the empty Secrets Manager secret `<environment>/identity/jwt`. Before starting the Identity ECS service, populate it with RSA key fields:

```powershell
aws secretsmanager put-secret-value `
  --secret-id clouddoc-dev/identity/jwt `
  --secret-string '{\"privateKey\":\"<BASE64_PKCS8_PRIVATE_KEY>\",\"publicKey\":\"<BASE64_PUBLIC_KEY>\"}'
```

Use the corresponding production secret name for production. Do not commit key values or place them in tfvars.

## ECS and frontend deployment scripts

```powershell
./scripts/deploy-ecr.ps1 -Environment dev -Region eu-west-1 -Tag <tag>
./scripts/deploy-frontend.ps1 -Environment dev -Region eu-west-1 -FrontendBucketName <bucket> -CloudFrontDistributionId <distribution-id>
./scripts/deploy-ecs.ps1 -Environment dev -Region eu-west-1
```

GitHub Actions also provides a manually dispatched `Deploy CloudDoc to AWS` workflow. Configure environment secrets `AWS_DEPLOY_ROLE_ARN`, `AWS_REGION`, `FRONTEND_BUCKET_NAME`, and `CLOUDFRONT_DISTRIBUTION_ID`.

## Build and push images

Build and push from the repository root with the deployment script:

```powershell
./scripts/deploy-ecr.ps1 -Environment dev -Region eu-west-1 -Tag <tag>
```

The script builds Identity, Document, Processing, and Enrichment with their service Dockerfiles and pushes both a commit tag and `latest`.

## Deploy frontend artifacts

After frontend build:

```powershell
npm --prefix frontend run build
aws s3 sync frontend/dist/clouddoc-frontend/browser s3://<frontend-bucket> --delete
aws cloudfront create-invalidation --distribution-id <distribution-id> --paths "/*"
```

The exact Angular output directory should be verified from `angular.json`.

## Destroy dev safely

```powershell
terraform plan -destroy -var-file=terraform.tfvars
terraform destroy -var-file=terraform.tfvars
```

RDS final snapshot behavior and deletion protection depend on tfvars. Verify they are disabled for disposable dev before destruction.

## Validation

The repository environment currently reports Terraform is not installed, so local format/init/validate were not executable here. Run the commands above after installing Terraform.

Do not run `terraform apply` until AWS credentials and permissions are available and a plan has been reviewed.

## Cost drivers

- NAT gateways and data processing
- Fargate CPU and memory
- ALB
- RDS instance and Multi-AZ standby
- CloudFront and WAF
- S3 storage and CloudWatch logs
- SQS/SNS/Textract/Bedrock API usage

Development disables NAT and Multi-AZ by default. Interface VPC endpoints may also incur hourly/traffic costs and can be disabled with `enable_interface_endpoints=false`.

## Security

- RDS and ECS run in private subnets.
- Document/frontend buckets block public access.
- S3 document objects use SSE-KMS and TLS-only policies.
- ECS uses task execution/task roles and no static AWS credentials.
- RDS credentials are generated by AWS and exposed only through Secrets Manager.
- WAF protects CloudFront.
- WAF and CloudFront are only for the public CDN entry point.
