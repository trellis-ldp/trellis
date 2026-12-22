# trellis-triplestore

This module implements the core persistence layer of Trellis using a triplestore.

It also provides a simple, in-memory namespace service that defines prefixes for common vocabularies. Additional
prefixes can be set with `trellis.namespace.mapping`, a comma-separated list of `prefix=namespace` pairs.
