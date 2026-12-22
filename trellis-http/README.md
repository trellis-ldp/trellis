# trellis-http

This module defines all of the HTTP interactions for a Trellis server. This module is independent of any particular service implementations.

The interaction patterns defined here conform to the [W3C LDP](https://www.w3.org/TR/ldp/), [Memento](https://tools.ietf.org/html/rfc7089)
and other specifications.

## Constraints

A set of constraints on a Trellis server defining the rules that govern valid RDF.

These rules consist of:

  * No inappropriate LDP properties -- certain LDP properties can only be modified if the interaction model permits it
  * LDP Resource types cannot be set or changed by changing RDF triples
  * Certain properties (`acl:accessControl`, `ldp:membershipResource`) must be used with "in-domain" resources
  * Certain properties must have a range of a IRI and have a max-cardinality of 1 (`ldp:membershipResource`, `ldp:hasMemberRelation`, `ldp:isMemberOfRelation`, `ldp:insertedContentRelation`, `ldp:inbox`, `acl:accessControl`, `oa:annotationService`)

User-supplied RDF is validated against these rules.
