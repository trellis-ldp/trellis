# Trellis Linked Data Server

A scalable platform for building [linked data](https://www.w3.org/TR/ldp/) applications.

[![GitHub CD](https://github.com/trellis-ldp/trellis/actions/workflows/cd-config.yml/badge.svg)](https://github.com/trellis-ldp/trellis/actions/workflows/cd-config.yml)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=trellis-ldp_trellis&metric=coverage)](https://sonarcloud.io/summary/new_code?id=trellis-ldp_trellis)
![Maven Central](https://img.shields.io/maven-central/v/org.trellisldp/trellis-api.svg)

Trellis is a rock-solid, enterprise-ready linked data server.
The quickest way to get started with Trellis is to use
a pre-built [Docker container](#docker-containers).

Trellis is built on existing [Web standards](https://github.com/trellis-ldp/trellis/wiki/Web-Standards).
It is modular, extensible and fast.

* [Wiki](https://github.com/trellis-ldp/trellis/wiki)
* [API Documentation](https://www.trellisldp.org/docs/trellis/current/apidocs/) (JavaDocs)
* [Website](https://www.trellisldp.org)

All source code is open source and licensed as Apache 2. Contributions are always welcome.

## Docker Containers

Docker containers for Trellis are published on the
[GitHub Container Registry](https://github.com/orgs/trellis-ldp/packages?repo_name=trellis)
for all stable releases. More details are available on the
[Trellis Wiki](https://github.com/trellis-ldp/trellis/wiki/Dockerized-Trellis).

Starting with Trellis 0.21.0, two images are available, where `VERSION` is a Trellis release. In 0.20.0, they were named
`trellis-triplestore` and `trellis-database`:

```bash
# Resources stored in an embedded or remote triplestore
docker pull ghcr.io/trellis-ldp/trellis-fedora-triplestore:VERSION

# Resources stored in a PostgreSQL database
docker pull ghcr.io/trellis-ldp/trellis-fedora-database:VERSION
```

The database image applies its schema at startup. Point it at a PostgreSQL database with the standard
Quarkus datasource settings:

```bash
docker run -p 8080:8080 \
    -e QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://db.example.com:5432/trellis \
    -e QUARKUS_DATASOURCE_USERNAME=trellis \
    -e QUARKUS_DATASOURCE_PASSWORD=... \
    ghcr.io/trellis-ldp/trellis-fedora-database:VERSION
```

Both images serve linked data on port 8080. Health checks, Prometheus metrics and the OpenAPI document are served
separately, on the management port 9000: `/q/health` (with `/q/health/live` and `/q/health/ready`), `/q/metrics`
and `/q/openapi`. Expose port 9000 only to your infrastructure, for instance to Kubernetes probes and a metrics
scraper. Set `QUARKUS_MANAGEMENT_PORT` to use a different port.

Errors are returned as [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details, with the
`application/problem+json` media type. LDP headers, such as `Link` headers for violated constraints, are kept.

Both images store binaries and mementos as files, under `/deployments/data` by default; mount a volume there
to keep them. The triplestore image also keeps its RDF data there, unless `TRELLIS_TRIPLESTORE_RDF_LOCATION`
points it at a remote triplestore's URL.

The `trellis-fedora-triplestore-aws` and `trellis-fedora-database-aws` images store binaries and mementos in
Amazon S3 instead, and publish notifications to Amazon SNS. Set the buckets and the topic, along with the AWS region;
credentials come from the standard AWS provider chain, such as environment variables or an IAM role:

```bash
docker run -p 8080:8080 \
    -e AWS_REGION=us-east-1 \
    -e TRELLIS_AWS_BINARY_BUCKET=my-binaries \
    -e TRELLIS_AWS_MEMENTO_BUCKET=my-mementos \
    -e TRELLIS_AWS_TOPIC=arn:aws:sns:us-east-1:123456789012:trellis \
    ghcr.io/trellis-ldp/trellis-fedora-triplestore-aws:VERSION
```

`TRELLIS_AWS_BINARY_PATH_PREFIX` and `TRELLIS_AWS_MEMENTO_PATH_PREFIX` add an optional prefix to the object keys.

To accept JWT bearer tokens, set `MP_JWT_VERIFY_PUBLICKEY_LOCATION` to your identity provider's JWKS URL. The LWS
applications use `QUARKUS_OIDC_AUTH_SERVER_URL` instead, which is the issuer URL of the authorization server. They also
need `TRELLIS_HTTP_BASE_URL`, which is the public URL of the server. Without these two settings, they do not start.

The agent of a request is the `sub` claim of the token, which must be an absolute URI. Otherwise the response is
`401 Unauthorized`. The server does not use the `webid` claim.

Other settings are described on the [Module Configuration](https://github.com/trellis-ldp/trellis/wiki/Module-Configuration)
page; any of them can be set as an environment variable, such as `TRELLIS_HTTP_BASE_URL` for `trellis.http.base-url`.

## Building Trellis

In most cases, you won't need to compile Trellis. Released components are available on Maven Central,
and released versions of the application can be [downloaded](https://www.trellisldp.org/download.html)
from the Trellis website. However, if you want to build the latest snapshot, you will need Java 21+.
The software can be built with [Maven](https://maven.apache.org/what-is-maven.html) using this command:

```bash
./mvnw install
```

Some tests run PostgreSQL in a container, so they need Docker. To build without running the tests, add
`-DskipTests`. On Windows, the tests that need Docker are skipped.

The applications are built in `apps/fedora-triplestore` and `apps/fedora-database`. For example, this runs the
triplestore application, with its data stored under `data/` in the current directory:

```bash
java -jar apps/fedora-triplestore/target/quarkus-app/quarkus-run.jar
```

Add `-Paws` to build the applications with S3 and SNS. Their tests then run against an AWS emulator, started by
Quarkus Dev Services in a container.
