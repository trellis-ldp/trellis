# Trellis Linked Data Server

A scalable platform for building [linked data](https://www.w3.org/TR/ldp/) applications.

[![GitHub CD](https://github.com/trellis-ldp/trellis/actions/workflows/cd-config.yml/badge.svg)](https://github.com/trellis-ldp/trellis/actions/workflows/cd-config.yml)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=trellis-ldp_trellis&metric=coverage)](https://sonarcloud.io/summary/new_code?id=trellis-ldp_trellis)
![Maven Central](https://img.shields.io/maven-central/v/org.trellisldp/trellis-api.svg)

Trellis is a rock-solid, enterprise-ready linked data server.
The quickest way to get started with Trellis is to use
a pre-built [docker container](https://github.com/trellis-ldp/trellis/pkgs/container/trellis-triplestore).

Trellis is built on existing [Web standards](https://github.com/trellis-ldp/trellis/wiki/Web-Standards).
It is modular, extensible and fast.

* [Wiki](https://github.com/trellis-ldp/trellis/wiki)
* [Mailing List](https://groups.google.com/group/trellis-ldp)
* [API Documentation](https://www.trellisldp.org/docs/trellis/current/apidocs/) (JavaDocs)
* [Website](https://www.trellisldp.org)

All source code is open source and licensed as Apache 2. Contributions are always welcome.

## Docker Containers

Docker containers for Trellis are published on the
[GitHub Container Registry](https://github.com/trellis-ldp/trellis/pkgs/container/trellis-triplestore)
for all stable releases. More details are available on the
[Trellis Wiki](https://github.com/trellis-ldp/trellis/wiki/Dockerized-Trellis).

Two images are available, where `VERSION` is a Trellis release:

```bash
# Resources stored in an embedded or remote triplestore
docker pull ghcr.io/trellis-ldp/trellis-triplestore:VERSION

# Resources stored in a PostgreSQL database
docker pull ghcr.io/trellis-ldp/trellis-database:VERSION
```

The database image applies its schema at startup. Point it at a PostgreSQL database with the standard
Quarkus datasource settings:

```bash
docker run -p 8080:8080 \
    -e QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://db.example.com:5432/trellis \
    -e QUARKUS_DATASOURCE_USERNAME=trellis \
    -e QUARKUS_DATASOURCE_PASSWORD=... \
    ghcr.io/trellis-ldp/trellis-database:VERSION
```

Both images store binaries and mementos as files, under `/deployments/data` by default.

## Building Trellis

In most cases, you won't need to compile Trellis. Released components are available on Maven Central,
and the deployable application can be [downloaded](https://www.trellisldp.org/download.html) directly
from the Trellis website. However, if you want to build the latest snapshot, you will need, at the very least,
to have Java 21+ available. The software can be built with [Maven](https://maven.apache.org/what-is-maven.html) using this command:

```bash
./mvnw install
```

## Related projects

* [py-ldnlib](https://github.com/trellis-ldp/py-ldnlib) A Python3 library for linked data notifications
* [static-ldp](https://github.com/trellis-ldp/static-ldp) A PHP application that serves static files as LDP resources
* [camel-ldp-recipes](https://github.com/trellis-ldp/camel-ldp-recipes) Integration workflows built with [Apache Camel](https://camel.apache.org)

