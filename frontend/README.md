# CloudDoc frontend

Angular standalone application for the CloudDoc invoice and receipt processing platform.

## Stack

- Angular 20, TypeScript strict mode, standalone components and Router
- Angular HttpClient with a bearer-token interceptor
- Responsive SCSS design system (no component library dependency)
- API integration with Identity, Document, Processing and Enrichment services

## Run locally

Requirements: Node.js 20.19+ or 22.12+, npm, and the four CloudDoc backend services.

```bash
cd frontend
npm install
npm start
```

The development server runs on the Angular CLI default port. The proxy maps:

| Browser prefix | Backend |
| --- | --- |
| `/_api/identity` | `http://localhost:8081` |
| `/_api/documents` | `http://localhost:8082` |
| `/_api/processing` | `http://localhost:8083` |
| `/_api/enrichment` | `http://localhost:8084` |

The proxy strips the prefix and forwards the remaining path to the corresponding service. Adjust `proxy.conf.json` for a different local backend topology. Production deployments should replace the API base paths in `src/environments/environment.ts` with the deployment's same-origin gateway routes.

## Features

- Sign in and registration; profile and company membership are loaded after authentication.
- In-memory JWT session only. The access token is not written to local or session storage. A 401 clears the session; the current identity API does not expose a refresh-token endpoint.
- Document listing, type/status filters, direct presigned S3 upload, download links, and administrator deletion.
- Review queue derived from the document list and per-document processing status calls because the current backend has no dedicated queue endpoint.
- Review decisions and corrections to extracted summary fields and line items, including adding a missing summary field and recording a correction reason. AI enrichment suggestions remain clearly distinguished from verified extraction.
- Analytics with totals and trends kept separate by currency.

## Important integration notes

1. The browser sends the bearer token only to the CloudDoc API proxy. Presigned S3 uploads use the storage URL and the exact headers returned by the Document Service; the API interceptor does not attach authorization to that URL.
2. Configure the S3 bucket CORS policy to allow the deployed frontend origin and the required PUT method/headers. The storage service's signed headers must be honored.
3. The review queue fans out status requests for uploaded documents. For larger workspaces, consider adding a backend queue endpoint or a bulk status endpoint rather than increasing browser concurrency.
4. Analytics totals and category values are rendered per currency; the UI intentionally does not add different currencies together.
5. Bedrock enrichment is displayed as an AI suggestion and is not treated as authoritative financial data.
6. Document deletion confirmation explains that source file and document metadata are removed while processing records and review history remain. A 409 response for an in-progress registered upload is shown as a recoverable state.
7. Backend authorization remains authoritative. Frontend role checks are for presentation only.

## Current scope and follow-ups

This first frontend implementation includes the overview, document library, review queue, analytics, and authentication flows. A dedicated document detail route with a full extraction/line-item viewer, a production charting library, automated component tests, and production gateway configuration are not yet included. Validate all routes against a running backend and confirm the S3 CORS configuration before deployment.

## Build

```bash
npm run build
```
