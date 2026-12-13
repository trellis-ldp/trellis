#!/bin/bash
set -euo pipefail

VERSION=$(./mvnw -q help:evaluate -Dexpression=project.version -DforceStdout)
if [[ -z $VERSION ]]; then
    echo "Unable to determine the project version" >&2
    exit 1
fi

# Publish releases only
if [[ $VERSION != *SNAPSHOT* ]]; then

    ./mvnw package -pl apps/triplestore,apps/database -am -Ppublish

    ##################################
    # Quarkus-based application images
    ##################################
    for APP in triplestore database; do
        IMAGE=ghcr.io/trellis-ldp/trellis-$APP

        docker build -f apps/$APP/src/main/docker/Dockerfile.jvm -t "$IMAGE:$VERSION" apps/$APP
        docker push "$IMAGE:$VERSION"
    done
fi
