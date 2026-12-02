# registry-rest-api

Dynamic REST API service for the Data Factory layer. Loads database metadata at startup and exposes generated CRUD/search endpoints over a PostgreSQL registry schema.

## Prerequisites

- Java 21
- Maven 3.8+. The build command below requires a configured `nexus` Maven profile.
- PostgreSQL access (direct or via port-forward)
- MinIO / Ceph S3-compatible storage access

## Build

```bash
mvn clean package -P nexus
```

## Running Locally

### 1. Port-forward the database

Forward the remote PostgreSQL to `localhost:5433`:

```bash
kubectl port-forward svc/postgresql 5433:5432 -n <registry-namespace>
```

Download the SSL certificates for the target cluster (CA cert, client cert, client key) to a local directory.

### 2. Configure `application-local.yaml`

Fill in `src/main/resources/application-local.yaml` with your local values:

| Placeholder | Description |
|---|---|
| `<path/to/aws-ceph.crt>` | Path to the Ceph/MinIO TLS CA certificate (Spring SSL bundle) |
| `<path/to/cacert.crt>` | Path to the PostgreSQL CA certificate |
| `<path/to/client.crt>` | Path to the PostgreSQL client certificate |
| `<path/to/client.key>` | Path to the PostgreSQL client key |
| `<db-name>` | Database name (e.g. `<env>_registry`) |
| `<db-username>` | Database role with access to `registry` and `public` schemas |
| `<db-password>` | Password for the database role |
| `<minio-endpoint>` | MinIO/Ceph HTTP(S) endpoint |
| `<lowcode-file-storage-access-key>` | MinIO access key for the lowcode file storage bucket |
| `<lowcode-file-storage-secret-key>` | MinIO secret key for the lowcode file storage bucket |
| `<lowcode-file-storage-bucket>` | Bucket name for lowcode file / form-data storage |
| `<datafactory-ceph-access-key>` | MinIO access key for the datafactory Ceph bucket |
| `<datafactory-ceph-secret-key>` | MinIO secret key for the datafactory Ceph bucket |
| `<datafactory-ceph-bucket>` | Bucket name for datafactory form-data storage |
| `<file-ceph-access-key>` | MinIO access key for the file Ceph bucket |
| `<file-ceph-secret-key>` | MinIO secret key for the file Ceph bucket |
| `<file-ceph-bucket>` | Bucket name for datafactory file storage |

Security and signature validation are disabled in the `local` profile. Kafka and tracing health checks are also disabled.

### 3. Run

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local -P nexus
```

The service starts on port `8080` by default. OpenAPI UI is available at `http://localhost:8080/openapi`.

## Deploying to an Environment

The service is packaged as a Spring Boot fat JAR and deployed via the Helm chart in `deploy-templates/`.

Required environment variables / Kubernetes secrets:

| Variable | Description |
|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME` | PostgreSQL connection details |
| `DB_USERNAME`, `DB_PASSWORD` | Registry schema credentials |
| `METADATA_DB_USERNAME`, `METADATA_DB_PASSWORD` | Public schema credentials (defaults to `DB_USERNAME`/`DB_PASSWORD`) |
| `CEPH_BUCKET_NAME` | Ceph bucket for general file storage |
| `LOWCODE_FILE_CEPH_BUCKET_NAME` | Bucket for lowcode file storage |
| `DATAFACTORY_CEPH_BUCKET_NAME` | Bucket for datafactory Ceph storage |
| `DATAFACTORY_FILE_CEPH_BUCKET_NAME` | Bucket for datafactory file storage |

Additional config is mounted at `/app/config/application.yaml` and `/app/config/config.yaml` by the platform operator (Keycloak realm, Ceph endpoints, etc.).
