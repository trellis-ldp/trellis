# LDP conformance reports

These files are used by the [LDP Conformance](../workflows/conformance.yml) workflow to run the
[LDP test suite](https://github.com/trellis-ldp/ldp-testsuite) against the Trellis containers.

To run the suite locally (this requires Docker and Java 21 or later):

    .github/conformance/run.sh fedora-triplestore ghcr.io/trellis-ldp/trellis-triplestore:0.20.0 0.20.0 target/ldp
    python3 .github/conformance/summarize.py "Triplestore" target/ldp https://www.trellisldp.org/ldp/report-mp-ts

Reports are published at `https://www.trellisldp.org/ldp/`:

| Location | Contents |
|---|---|
| `report/` | The latest release, with the database container |
| `report-mp-pg/`, `report-mp-ts/` | The latest release, with the database and triplestore containers |
| `releases/<version>/<app>/` | Each release; before 0.21.0, `<app>` has no `fedora-` prefix |
| `snapshot/<app>/` | The most recent commit to `main` |

To publish reports for an existing release, run the workflow manually with the tag of that release.
