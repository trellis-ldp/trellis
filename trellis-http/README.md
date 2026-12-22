# trellis-http

This module defines all of the HTTP interactions for a Trellis server. This module is independent of any particular persistence implementation.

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

## Audit

A default implementation of an audit service for Trellis.
The `DefaultAuditService` class generates audit-related data for
standard create/update/delete operations using the PROV vocabulary.

A client can retrieve these data with a Prefer header such as:

```http
Prefer: return=representation; include="http://www.trellisldp.org/ns/trellis#PreferAudit"
```

### Create events

A sample `create` event will follow this structure:

```turtle
<https://example.com/resource>
        prov:wasGeneratedBy  _:b0 .

_:b0    rdf:type                prov:Activity ;
        rdf:type                as:Create ;
        prov:wasAssociatedWith  <https://example.com/user/1> ;
        prov:atTime      "2017-10-23T19:48:16.076Z"^^xsd:dateTime .
```

### Update events

A sample `update` event will follow this structure:

```turtle
<https://example.com/resource>
        prov:wasGeneratedBy  _:b1 .

_:b1    rdf:type                prov:Activity ;
        rdf:type                as:Update ;
        prov:wasAssociatedWith  <https://example.com/user/1> ;
        prov:atTime      "2017-10-23T19:48:16.076Z"^^xsd:dateTime .
```

### Delete events

A sample `delete` event will follow this structure:

```turtle
<https://example.com/resource>
        prov:wasGeneratedBy  _:b2 .

_:b2    rdf:type                prov:Activity ;
        rdf:type                as:Delete ;
        prov:wasAssociatedWith  <https://example.com/user/1> ;
        prov:atTime      "2017-10-23T19:48:16.076Z"^^xsd:dateTime .
```

## RDF processing

The `org.trellisldp.jena` package implements the Trellis IOService using [Apache Jena](https://jena.apache.org).
This service handles all read (deserialization), write (serialization) and update (sparql-update)
operations, converting InputStreams into RDF-based structures.

### Remote JSON-LD documents

Trellis never loads remote JSON-LD documents. A request body that refers to a remote `@context` is rejected with a
`400 Bad Request` response, so contexts must be included in the request body. In an `Accept` header, only the profiles
defined by JSON-LD (expanded, compacted and flattened) are recognized; any other JSON-LD profile is ignored.
