# trellis-access

This module implements access control for [Linked Web Storage](https://w3c.github.io/lws-protocol/), based on
[access grants](https://w3c.github.io/lws-protocol/lws10-access/) and their
[ODRL profile](https://w3c.github.io/lws-protocol/lws10-odrl-profile/).

The module is not complete, and the Trellis applications do not use it yet. So far it has the rules that decide whether
a request is allowed.

## Who has access

Nothing is allowed by default. A request is allowed in one of two cases:

- **Full access.** A controller of the storage, or an administrator, uses a trusted application.
- **A grant.** At least one permission in an active grant allows every action that the request needs, or several
  permissions do so together.

An application is identified by the `client_id` claim of the access token. Each storage has its own list of trusted
applications for its controllers. A controller who uses any other application has only the access that grants give them.
A token whose `client_id` is the same as its `sub` does not involve a separate application, so it needs no trust. A
token without a `client_id` never gives full access.

## Configuration

| Name | Default | Description |
|---|---|---|
| `trellis.auth.admin-applications` | (none) | A comma-separated list of the client identifiers of the applications through which an administrator has full access to every storage. The value `*` trusts every application |

## Constraints

| Operand | Operators | Meaning |
|---|---|---|
| `client` | `eq`, `neq`, `isAnyOf`, `isAllOf`, `isNoneOf` | The application. A request without a client identifier never satisfies it |
| `dateTime` | `eq`, `neq`, `lt`, `lteq`, `gt`, `gteq` | The time of the request. The value needs a time zone |
| `purpose` | `eq`, `isAnyOf` | What the agent may use the data for. The server cannot enforce this, so it tells the agent in a `Link` header |

A permission with any other operand or operator, or with a value that is not valid, does not allow anything.
