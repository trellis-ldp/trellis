# trellis-lws

This module implements the [Linked Web Storage](https://w3c.github.io/lws-protocol/lws10-core/) (LWS) protocol for a
Trellis server. It uses the shared HTTP code in `trellis-http`, and it is independent of any particular persistence
implementation.

**This module is under development.** Clients can create, read, change and delete resources, and they can
change the links of a resource.

**Do not use this module in production.** Access grants are not implemented yet. When an application starts, it creates
the root container with a fixed ACL that lets everyone read and write every resource. Clients cannot read or change
this ACL.

## The storage description

A `GET` request to the base URL of the server returns the
[storage description](https://w3c.github.io/lws-protocol/lws10-core/#storage-description), which tells a client where
the root container is. It is a JSON document with the media type `application/cid`, and it is also available as
`application/ld+json`. Clients can read it without authentication. The server generates it, so clients cannot change
it.

## Authorization server

The LWS applications only accept access tokens from one authorization server. Set `quarkus.oidc.auth-server-url` to its
issuer URL. This setting is required: without it, the applications do not start.

The `iss` claim of a token must be exactly this URL, and the token must be signed with a key of the authorization server.
To find the keys, the application gets the
[metadata of the server](https://w3c.github.io/lws-protocol/lws10-oauth/), which is at
`/.well-known/lws-configuration`. If the issuer URL has a path, three settings are necessary. For example, these are the
settings for `https://authorization.example/realms/main`:

```properties
quarkus.oidc.auth-server-url=https://authorization.example
quarkus.oidc.discovery-path=.well-known/lws-configuration/realms/main
quarkus.oidc.token.issuer=https://authorization.example/realms/main
```

If a token has an unknown key, the application gets the keys again, at most once a minute. If the authorization
server is not available at startup, the application still starts, but until it can get the metadata, the response to a
request with a token is `500 Internal Server Error`. Requests without a token are not affected.

The audience (`aud`) of a token must include the URL of the storage, such as `https://example.com/`, or
`https://example.com/{tenant}/` if the server has several storages. The comparison is exact, including the trailing slash.
Otherwise the response is `401 Unauthorized`.

`trellis.http.base-url` is required: without it, or if it is not an absolute HTTP URL, the applications do not start. It
is the public URL of the server, and every URL in a response starts with it. The server does not use the `Host` and
`Forwarded` headers of a request for this. Otherwise, a service that receives a token from one of its users could use it
here, by sending its own URL in these headers. In dev mode, the default is `http://localhost:8080/`.

To tell clients where to get an access token, the server has
[metadata](https://w3c.github.io/lws-protocol/lws10-oauth/#protected-resource-metadata)
([RFC 9728](https://www.rfc-editor.org/rfc/rfc9728)) for every URL in a storage. To get the URL of the metadata, insert
`/.well-known/oauth-protected-resource` after the host. For example, this is the response for
`https://example.com/.well-known/oauth-protected-resource/storage/`:

```json
{
  "resource": "https://example.com/storage/",
  "authorization_servers": ["https://authorization.example"]
}
```

Clients can read the metadata without authentication. It is the same whether or not the resource exists.

A `401 Unauthorized` response has a [challenge](https://w3c.github.io/lws-protocol/lws10-oauth/) with the URL of the
storage (`realm`) and the URL of this metadata (`resource_metadata`). If the request had a token, the challenge also has
`error="invalid_token"`:

```
WWW-Authenticate: Bearer realm="https://example.com/", resource_metadata="https://example.com/.well-known/oauth-protected-resource/storage/", error="invalid_token"
```

The `TRELLIS_WEBAC_CHALLENGES`, `TRELLIS_WEBAC_REALM` and `TRELLIS_WEBAC_SCOPE` settings have no effect here.

If `trellis.http.base-url` has a path, such as `https://example.com/app/`, a proxy must also forward requests for
`https://example.com/.well-known/oauth-protected-resource/app/` to the server, without changing the rest of the path.

## Reading resources

| Request | Response |
|---|---|
| Container | A list of its members, described below. The RDF from the client is in its description |
| Data resource, which is any other resource that a client creates | The content of the resource, with support for range requests |
| Description | The RDF from the client about a container or a data resource |
| Linkset | The links of a container or a data resource, described below |

A data resource is always returned exactly as the client stored it, with the same media type. This is also true for RDF
documents: the server does not read them or convert them to another syntax. If the `Accept` header does not allow the
media type of the resource, the response is `406 Not Acceptable`.

Every container and data resource has a description. The `describedby` link of the resource refers to it. A description
is available as Turtle, which is the default, and as N-Triples. For any other type, such as JSON-LD, the response is
`406 Not Acceptable`.

Every successful response to a `GET` or `HEAD` request also has a link to the storage
(`rel="https://www.w3.org/ns/lws#storage"`). A resource links to its parent container (`rel="up"`), except for the root
container.

## Linksets

Every container and data resource has a linkset ([RFC 9264](https://www.rfc-editor.org/rfc/rfc9264)). The `linkset` link
of the resource refers to it. The linkset has the same links as the `Link` headers of the resource, except for the links
to its versions and to the pages of a listing:

| Relation type | Target |
|---|---|
| `linkset` | The linkset |
| `describedby` | The description |
| `https://www.w3.org/ns/lws#storage` | The storage |
| `type` | The types of the resource |
| `up` | The parent container. The root container does not have this link |
| Any other relation type | Any URL, from a client |

The media type is always `application/linkset+json`. If the `Accept` header does not allow it, the response is
`406 Not Acceptable`.

A `PUT` request replaces all of the links. Read the linkset, change it, and send the whole document with an `If-Match`
header that has the `ETag` of the linkset:

```json
{
  "linkset": [
    {
      "anchor": "https://example.com/storage/2ba0e4b1-3c5c-4a4d-8f39-6f5a8f1f3a52",
      "linkset": [{
        "href": "https://example.com/storage/2ba0e4b1-3c5c-4a4d-8f39-6f5a8f1f3a52/linkset",
        "type": "application/linkset+json"
      }],
      "describedby": [{"href": "https://example.com/storage/2ba0e4b1-3c5c-4a4d-8f39-6f5a8f1f3a52/description"}],
      "https://www.w3.org/ns/lws#storage": [{"href": "https://example.com/"}],
      "type": [{"href": "https://www.w3.org/ns/lws#DataResource"}, {"href": "http://www.w3.org/ns/ldp#Resource"}],
      "up": [{"href": "https://example.com/storage/"}],
      "license": [{"href": "https://creativecommons.org/licenses/by/4.0/"}]
    }
  ]
}
```

- The server manages the links in the table above. The document must have all of them, without any changes. Otherwise,
  the response is `409 Conflict`, with a link to the constraint (`rel="http://www.w3.org/ns/ldp#constrainedBy"`).
- Clients can add other types to a resource, but not LWS or LDP types.
- Clients cannot use the relation types of the links to versions: `original`, `timegate`, `timemap` and `memento`. In the
  linkset of a container, they also cannot use `first` and `next`, which are for the pages of its listing.
- Every link context must have an `anchor`. It can also be another resource. In a `Link` header, such a link has an
  `anchor` parameter. Only `type` and the relation types from clients can have another anchor.
- Relative URLs are resolved against the URL of the linkset, and the server returns absolute URLs.
- An invalid document is rejected with `400 Bad Request`, and any other media type with `415 Unsupported Media Type`.
- The `Link` headers for the links from clients can have at most 4000 characters in total, because many clients and
  proxies limit the size of headers. For a larger linkset, the response is `413`. To use another limit, set
  `trellis.lws.linkset.max-length`.

A `PATCH` request changes individual links, with JSON Patch ([RFC 6902](https://www.rfc-editor.org/rfc/rfc6902)). In a
path, `/` is written as `~1`. The paths depend on the positions in the document, so use an `If-Match` header here, too:

```json
[
  {"op": "add", "path": "/linkset/0/license", "value": [{"href": "https://creativecommons.org/licenses/by/4.0/"}]},
  {"op": "remove", "path": "/linkset/0/https:~1~1example.com~1relation"}
]
```

The patch applies to the document in the response to a `GET` request, and the rules above also apply to the result.
Either all of the operations have an effect, or none of them:

| Error | Response |
|---|---|
| The patch is not a valid JSON Patch document | `400 Bad Request` |
| An operation does not apply, such as a failed `test`, or it changes a link that the server manages | `409 Conflict` |
| There are more than 1000 operations, or the linkset becomes too large | `413` |
| The request has another media type | `415 Unsupported Media Type` |
| The result is not a valid linkset | `422` |

Everyone who can read a resource can see all of its links. Changing the links also changes the modification date of the
resource.

## Container listings

Every listing of a container has the
[LWS form](https://w3c.github.io/lws-protocol/lws10-core/#container-representation): the number of members, and the type,
media type, size and modification date of each member. It is available in these syntaxes, with the same content:

| `Accept` header | `Content-Type` of the response |
|---|---|
| `application/ld+json`, or no preference | `application/ld+json; profile="https://www.w3.org/ns/lws/v1"` |
| `application/json` | `application/json`, with the same document as JSON-LD |
| `text/turtle` | `text/turtle; profile="https://www.w3.org/ns/lws/v1"` |
| `application/n-triples` | `application/n-triples; profile="https://www.w3.org/ns/lws/v1"` |

The response has the LWS profile whichever profile the client asks for. A `Prefer` header does not change a listing,
because the members are a required part of it. In RDF, each member is the object of an `ldp:contains` triple.

The media type of a member does not include parameters such as `charset`, because in RDF it is a URI from the IANA
registry. The RDF terms for the media type and the size are `dcat:mediaType` and `dcat:byteSize`, as proposed in
[LWS issue 326](https://github.com/w3c/lws-protocol/issues/326). The LWS JSON-LD context does not have these terms yet,
and it does not define the modification date of a container.

A listing also has some of the properties that clients give to the members, by default only `dcterms:title`. In JSON, the
key is the full IRI of the property:

```json
{
  "id": "https://example.com/storage/2ba0e4b1-3c5c-4a4d-8f39-6f5a8f1f3a52",
  "type": "DataResource",
  "representations": [{"format": "text/turtle", "size": 1520}],
  "modified": "2026-12-31T00:00:00Z",
  "http://purl.org/dc/terms/title": "Shopping list"
}
```

To choose other properties, set `trellis.lws.exposed-properties` to a comma-separated list of IRIs. An empty value turns
this off. The storage description has the same list, in its `ExposedMetadata` capability. **Anyone who can read a
container can see these properties of all of its members, including members that they cannot read.**

The subject of the property must be the URL of the member. Values that are blank nodes or have more than 1000
characters are left out; they are still in the description of the member. To use another limit, set
`trellis.lws.exposed-properties.max-length`. The properties of the container itself are in the listing of its parent.

The `ETag` is the same in every syntax. It also changes when a member on that page changes, because the listing describes
the members.

A container with more than 500 members is returned in pages. To use another page size, set `trellis.lws.page-size`. A
smaller container is returned whole, without the links below.

A `GET` request to the container returns the first page. These links are in the `Link` headers of each page:

| Link | Target |
|---|---|
| `rel="first"` | The first page, which is the container itself |
| `rel="next"` | The next page. The last page does not have this link |

Clients should follow these links and not create the URLs of pages themselves. Each page describes the
container and lists only the members on that page. The subject is always the container, not the page.

A member that stays in the container while a client reads all of the pages appears exactly once. A member that is added
or removed in that time may or may not appear. The order of the members has no meaning.

Pages are read-only, and each one has its own `ETag`.

## Creating and deleting resources

A `POST` request to a container creates a resource in it. The server chooses the URL and returns it in the `Location`
header. It ignores a `Slug` header.

| Request | New resource |
|---|---|
| `Link: <http://www.w3.org/ns/ldp#BasicContainer>; rel="type"` | An empty container |
| Any other request | A data resource with the content of the request, whatever its media type |

The server manages containers, so a client cannot send any content for one: a request with a body is rejected with
`400 Bad Request`. To give a container a title or other metadata, change its description after creating it.

In the `Link` header, `https://www.w3.org/ns/lws#Container` has the same meaning as `ldp:BasicContainer`. Responses
about a container include both types. Responses about a data resource include `https://www.w3.org/ns/lws#DataResource`
and `ldp:Resource`. LWS may remove its own types, so clients should prefer the LDP types.

LWS does not distinguish between RDF and other content, so there is no `ldp:RDFSource` or `ldp:NonRDFSource`. A request
for one of these types, or for a direct or indirect container, is rejected with `400 Bad Request`.

A `DELETE` request removes a resource. A container must be empty, and the root container cannot be deleted. By default,
the server keeps the content of a deleted data resource. To remove it, set `trellis.http.purge-binary-on-delete` to
`true`.

A `DELETE` request can have a `Depth` header. The value `0` has the same meaning as no header, and
`infinity` starts a recursive deletion. The response to any other value is `400 Bad Request`.

### Recursive deletion

A `DELETE` request with `Depth: infinity` deletes a resource and everything that it contains. The server does this in
the background, whatever the number of resources. The response is `202 Accepted`, and its `Location` header has the URL
of the status, which is a JSON document:

```json
{
  "id": "https://example.com/operations/0d6c4b1e-7a52-4f0e-9d3b-5a1c8e2f6b47",
  "target": "https://example.com/storage/2ba0e4b1-3c5c-4a4d-8f39-6f5a8f1f3a52",
  "state": "running",
  "checked": 2500,
  "deleted": 1200,
  "created": "2026-05-04T10:15:30Z"
}
```

The `state` is `pending`, `running`, `succeeded` or `failed`. A finished deletion also has a `finished` time, and a
failed one has an `error` with the reason.

- The server first checks that the client may delete every resource. If the client may not, the deletion fails and
  nothing is deleted.
- If the deletion fails later, for example because the permissions have changed, the resources that are already deleted
  stay deleted. The client can send the request again.
- A second request for the same resource does not start another deletion. The `Location` header has the URL of the
  status of the first one. If another agent started that deletion, the response is `409 Conflict`.
- Only the agent that started a deletion, or an administrator, can read its status. For anyone else, the response is
  `404 Not Found`. Without authentication, anyone who has the URL of the status of an anonymous deletion can read it.
- The status is available for 24 hours after the deletion has finished. To change this, set
  `trellis.lws.operation-retention` to an ISO 8601 duration, such as `P7D`.
- The `If-Match` header can have the `ETag` of the first page of the container listing. This only protects against
  changes to the container and the members on that page, not against changes deeper in the hierarchy.

## Changing resources

| Resource | `PUT` | `PATCH` |
|---|---|---|
| Data resource | Replaces the content, but not the description | Not allowed |
| Description of a container or a data resource | Replaces the RDF from the client | Changes the RDF from the client |
| Container | Not allowed. Use its description | Not allowed. Use its description |
| Linkset | Replaces the links | Changes the links |
| Configured extension graph | Not allowed | Not allowed |

A `PUT` request to a description must have Turtle or N-Triples. For any other type, such as JSON-LD, the response is
`415 Unsupported Media Type`. A `PATCH` request to a description uses SPARQL Update
(`application/sparql-update`), and a `PATCH` request to a linkset uses JSON Patch (`application/json-patch+json`).

These requests never create a resource. If the resource does not exist, the response is `404 Not Found`, or `410 Gone`
if it was deleted. A `PUT` request can change the media type of a data resource.

To avoid overwriting the changes of another client, send an `If-Match` header with the `ETag` of the resource. To
require this for `PUT` requests, set `trellis.http.precondition-required` to `true`. If the server detects that another
request changed the resource at the same time, the response is `409 Conflict`.

The server keeps the earlier content of a data resource after a `PUT` request. Clients can read it only if the server
keeps versions.

## Versions

Versions are not part of LWS, so they are off by default. To turn them on, set `trellis.http.versioning` to `true`. The
server then stores a version each time that a client creates a resource or changes its content, its description or its
links. The storage layer must also support versions: `trellis.file.memento` must not be `false`.

Clients can read versions with [Memento](https://www.rfc-editor.org/rfc/rfc7089):

| Request | Response |
|---|---|
| `{resource}/timemap` | The list of the versions |
| `{resource}/versions/{time}` | The resource as it was at that time, in seconds since 1970 |
| `{resource}` with an `Accept-Datetime` header | A redirect to the version from that time |

- Versions are read-only.
- A version does not include the links from clients.
- There is at most one version for each second. If a resource changes more than once in a second, only one of those
  changes has a version.
- A resource has no versions from the time when they were turned off.
- A version of a container includes its description and the members that it had at that time. Adding or removing a
  member does not store a new version. A client can leave out parts of the version with a
  `Prefer: return=representation` header.
- The versions of a deleted resource are not available.
- If the server cannot store a version, it logs a warning, and the request still succeeds.

## URLs

| Resource | URL |
|---|---|
| Storage description | `/` |
| Root container | `/storage/` |
| Every other resource | `/storage/{uuid}` |
| Description | `{resource}/description` |
| Linkset | `{resource}/linkset` |
| Versions, if they are turned on | `{resource}/timemap` and `{resource}/versions/{time}` |
| Page of a container listing | `{resource}/pages/{cursor}` |
| Configured extension graph | `{resource}/{name}` |
| Status of a recursive deletion | `/operations/{uuid}` |
| OAuth metadata of a URL | `/.well-known/oauth-protected-resource{path}` |

To use another name instead of `storage`, set `trellis.lws.root-name`. Set it before the first start: if the name
changes later, the server creates a new, empty root container, and the existing resources are not available.
The name cannot be `operations`.

By default, a server has one storage. To have one for each tenant, set `trellis.lws.tenancy` to `multi` before the first
start. Every URL in the table, except for the OAuth metadata, then starts with the ID of the tenant, which is a UUID:
the storage description is at `/{tenant}/`, and the root container is at `/{tenant}/storage/`. There is nothing at `/`.
The server does not create a storage when it starts, and there is no way for an administrator to create one yet.

The auxiliary resources of the root container are directly under it, for example `/storage/linkset`.

The names `acl`, `description`, `linkset`, `pages`, `timemap` and `versions` are reserved. An application does not start
if one of them is used as a name in `trellis.http.extension-graphs`, or if a name refers to a graph that the server
uses itself, such as `trellis:PreferAccessControl`. There are no ACL resources, so a URL that ends with
`/acl` never refers to a resource.
