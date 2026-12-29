# trellis-lws

This module implements the [Linked Web Storage](https://w3c.github.io/lws-protocol/lws10-core/) (LWS) protocol for a
Trellis server. It uses the shared HTTP code in `trellis-http`, and it is independent of any particular persistence
implementation.

**This module is under development.** Clients can create, read and delete resources, but they cannot change them yet.
Linksets, versions and the pages of a container listing are not available yet either.

**Do not use this module in production.** Access grants are not implemented yet. When an application starts, it creates
the root container with a fixed ACL that lets everyone read and write every resource. Clients cannot read or change
this ACL.

## Reading resources

| Request | Response |
|---|---|
| Container | The RDF from the client, and an `ldp:contains` triple for each member |
| RDF resource | The RDF from the client |
| Any other resource | The content of the resource, with support for range requests |
| Description | The RDF from the client about a container or a binary resource |

Containers and RDF resources also include the triples that the server manages. A client can leave out parts of the
response with a `Prefer: return=representation` header.

The `describedby` link of a resource refers to its description. An RDF resource describes itself, so it has no separate
description.

## Creating and deleting resources

A `POST` request to a container creates a resource in it. The server chooses the URL and returns it in the `Location`
header. It ignores a `Slug` header.

| Request | New resource |
|---|---|
| `Link: <http://www.w3.org/ns/ldp#BasicContainer>; rel="type"` | A container. Any RDF in the request becomes its description |
| An RDF media type, such as `text/turtle` | An RDF resource |
| Any other media type | A binary resource |

Direct and indirect containers are not supported.

A `DELETE` request removes a resource. A container must be empty, and the root container cannot be deleted. By default,
the server keeps the content of a deleted binary resource. To remove it, set `trellis.http.purge-binary-on-delete` to
`true`.

## URLs

| Resource | URL |
|---|---|
| Root container | `/storage/` |
| Every other resource | `/storage/{uuid}` |
| Description | `{resource}/description` |
| Linkset | `{resource}/linkset` |
| Versions | `{resource}/timemap` and `{resource}/versions/{time}` |
| Page of a container listing | `{resource}/pages/{cursor}` |
| Configured extension graph | `{resource}/{name}` |

The auxiliary resources of the root container are directly under it, for example `/storage/linkset`.

The names `acl`, `description`, `linkset`, `pages`, `timemap` and `versions` are reserved. An application does not start
if one of them is used as a name in `trellis.http.extension-graphs`, or if a name refers to a graph that the server
uses itself, such as `trellis:PreferAccessControl`. There are no ACL resources, so a URL that ends with
`/acl` never refers to a resource.
