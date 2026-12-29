# trellis-lws

This module implements the [Linked Web Storage](https://w3c.github.io/lws-protocol/lws10-core/) (LWS) protocol for a
Trellis server. It uses the shared HTTP code in `trellis-http`, and it is independent of any particular persistence
implementation.

**This module is under development.** It builds and reads URLs, but it does not serve any resources yet.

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
if one of them is used as a name in `trellis.http.extension-graphs`. There are no ACL resources, so a URL that ends with
`/acl` never refers to a resource.
