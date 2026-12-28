# Security policy

## Report a vulnerability

Use **Security → Report a vulnerability** on GitHub if available. Otherwise, use a private contact method listed on [Amirreza Hakam’s profile](https://github.com/AmirrezaHakam). If no private channel is listed, open an issue asking for one and omit technical details.

Include the affected revision, platform, role, impact and minimal reproduction steps using synthetic records. For branch access issues, describe the expected and observed permissions with fictional branch labels. Keep the report private during investigation.

## Protect operational data

- Never commit `.env*` files, credentials, signing keys, supplier pricing, live inventory, staff data or private branch identifiers.
- Use an isolated development project. Keep privileged Supabase keys on the server. Client builds expose bundled configuration.
- Review screenshots, logs and spreadsheet exports before sharing. Remove names, contact details, authorization headers and identifying stock records.
- If a secret leaks, revoke or rotate it promptly. Notify the maintainer privately with the time and location of exposure. Omit the exposed value.
