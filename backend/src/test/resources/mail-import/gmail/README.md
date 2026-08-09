# Gmail MIME fixtures

These fixtures are deterministic parser inputs for the mail-import adapter. They were produced from authorized sample structures and anonymized before being added to the repository.

- All addresses, message IDs, merchant values, transaction IDs, URLs, and header signatures are synthetic.
- `forwarded-id.eml` keeps only forwarding and authentication-header structure.
- `malformed-multipart.eml` declares a boundary that its body does not use.
- `oversized-part.eml` contains an 11,000-byte synthetic attachment body for future parser size-limit coverage.

Fixtures contain no mailbox credentials, OAuth tokens, browser verification URLs, or raw user data. They do not represent a successful external Gmail acceptance test.
