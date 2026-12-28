#!/bin/bash
#
# Run the LDP test suite against a Trellis container image.
#
# usage: run.sh <fedora-triplestore|fedora-database> <image> <version label> <output directory>
#
# Reports are written as {basic,direct,indirect}.{html,ttl,jsonld}. Conformance failures are recorded in the
# reports and do not affect the exit status: this only fails if the suite could not be run properly.
#
# Set LDP_TESTSUITE_JAR to use a local build of the test suite, and TRELLIS_PORT to change the local port.
set -euo pipefail

APP=$1
export TRELLIS_IMAGE=$2
LABEL=$3
OUTPUT=$4
export TRELLIS_PORT=${TRELLIS_PORT:-8080}

DIR=$(cd "$(dirname "$0")" && pwd)
BASE_URL=http://127.0.0.1:$TRELLIS_PORT
WORK=$(mktemp -d)

compose() {
    docker compose -p "trellis-conformance-$APP" -f "$DIR/$APP.yml" "$@"
}

cleanup() {
    local status=$?
    if [[ $status -ne 0 ]]; then
        compose logs --tail 100 >&2 || true
    fi
    compose down -v >&2 || true
    rm -rf "$WORK"
    exit "$status"
}
trap cleanup EXIT

# create <slug> <LDP type> <file>
create() {
    curl -sS --fail-with-body -o /dev/null "$BASE_URL/" \
        -H "Slug: $1" \
        -H "Link: <http://www.w3.org/ns/ldp#$2>; rel=\"type\"" \
        -H "Content-Type: text/turtle" \
        --data-binary "@$DIR/resources/$3.ttl"
}

# run_suite <basic|direct|indirect>
run_suite() {
    local type=$1 log="$WORK/$1.log" report="$WORK/$1/report/ldp-testsuite-execution-report"

    # The exit status is non-zero if any test fails or is skipped, so check the output instead
    java -jar "$JAR" --server "$BASE_URL/$type/" "--$type" --non-rdf --output "$WORK/$type" \
        --earl \
        --software "Trellis Linked Data Server $LABEL" \
        --shortname Trellis \
        --language Java \
        --homepage https://www.trellisldp.org \
        --assertor https://www.trellisldp.org \
        --developer "Aaron Coburn" > "$log" 2>&1 || true

    # If the set-up fails, then the suite skips its tests but still writes a report
    if grep -q '^Configuration Failures' "$log" || ! grep -qE 'Passes: [1-9]' "$log"; then
        echo "The $type container tests did not run properly" >&2
        tail -n 50 "$log" >&2
        return 1
    fi
    grep '^Total tests run' "$log" | sed "s/^/$type: /"

    cp "$report.html" "$OUTPUT/$type.html"
    cp "$report-earl.ttl" "$OUTPUT/$type.ttl"
    cp "$report-earl.jsonld" "$OUTPUT/$type.jsonld"
}

mkdir -p "$OUTPUT"

JAR=${LDP_TESTSUITE_JAR:-}
if [[ -z $JAR ]]; then
    JAR=$WORK/ldp-testsuite.jar
    curl -sSf --retry 3 -o "$JAR" https://www.trellisldp.org/ldp/ldp-testsuite.jar
fi

compose up -d
curl -sSf -o /dev/null --retry 60 --retry-delay 2 --retry-all-errors --retry-max-time 120 "$BASE_URL/" 2> /dev/null

create basic BasicContainer basic
create member_dc RDFSource member
create direct DirectContainer direct
create member_ic RDFSource member
create indirect IndirectContainer indirect

for TYPE in basic direct indirect; do
    run_suite "$TYPE"
done
