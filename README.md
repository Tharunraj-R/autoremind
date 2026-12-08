# AutoRemind

AutoRemind submits one approved WhatsApp template through Meta's official WhatsApp Cloud API. GitHub Actions runs it daily at 9:00 AM Asia/Kolkata (`03:30 UTC`) and supports manual dispatch. GitHub schedules are best effort and can run late.

The configured reminder is `dai subscription cancel pannu da time mudiya podhu apro 11000 gali`. Live sending and recipient consent are both off by default. An API acceptance response does not confirm delivery.

## Requirements and local setup

- Python 3.12
- A Meta business/app setup with WhatsApp Cloud API access
- A currently approved template compatible with the configured message parameter
- The recipient's explicit, current consent
- A GitHub repository with Actions enabled for hosted scheduling and persistent state

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
Copy-Item .env.example .env
```

Use the virtual environment interpreter for local commands. The dependency list includes `tzdata` for IANA timezone support on Windows. Keep `.env` private; it is ignored by Git. Never put tokens or real phone numbers in source, `config.json`, issue reports, or logs.

Local dry-run validates the configuration and does not reserve the daily slot or call any API:

```powershell
.\.venv\Scripts\python.exe -m src.main --dry-run
```

The normal local invocation is guarded and will not send with the example settings:

```powershell
.\.venv\Scripts\python.exe -m src.main
```

## Configuration and safeguards

`config.json` holds the reminder text, schedule, timezone, and persistent `enabled` switch. Do not put credentials or recipient numbers there. Set the following locally in `.env` or in GitHub Actions secrets/variables:

| Name | GitHub storage | Purpose |
| --- | --- | --- |
| `WHATSAPP_ACCESS_TOKEN` | Secret | Meta access token |
| `WHATSAPP_PHONE_NUMBER_ID` | Secret | Registered Cloud API sending number ID |
| `WHATSAPP_RECIPIENT_NUMBER` | Secret | Recipient in international digits, optionally with `+` |
| `WHATSAPP_API_VERSION` | Variable | Explicit supported Graph API version, such as `vNN.N`; verify with Meta before use |
| `WHATSAPP_TEMPLATE_NAME` | Variable | Approved template name |
| `WHATSAPP_TEMPLATE_LANGUAGE` | Variable | Approved language, for example `en_US` |
| `RECIPIENT_CONSENT` | Variable | `true` only while consent is current; otherwise `false` |
| `LIVE_SEND_ENABLED` | Variable | Must be deliberately set to `true` to allow sending; default is `false` |

Both `RECIPIENT_CONSENT=true` and `LIVE_SEND_ENABLED=true` are required, along with `enabled: true` and all valid credentials/template settings. The application submits only an approved template request and does not bypass WhatsApp policies. The API version has no assumed default; configure one Meta currently supports.

## Stop or resume automation

To stop immediately, turn off `LIVE_SEND_ENABLED` and/or `RECIPIENT_CONSENT` in the Actions variables, and disable the GitHub Actions workflow. Set `enabled` to `false` in `config.json` to keep the app disabled if the workflow is later re-enabled. For local control:

```powershell
.\.venv\Scripts\python.exe -m src.main --disable
.\.venv\Scripts\python.exe -m src.main --enable
```

Stop sending immediately if the recipient withdraws consent: set `RECIPIENT_CONSENT=false` and disable the workflow. Resume only after consent is renewed and the other deployment checks are satisfied. A reservation already written for today is retained even if sending was stopped afterward.

## Durable duplicate prevention

Before a live request, the application reserves a file in `.autoremind-state/` through the GitHub Contents API. The filename contains the delivery date in the configured timezone and a SHA-256 hash of the recipient, so the recipient number is not written into the ledger. The reservation is created without a file SHA; the workflow does not overwrite an existing day's reservation. A repeated scheduled or manual run sees the existing reservation and skips sending. The workflow concurrency group also serializes its own runs.

The reservation is written **before** contacting WhatsApp and is never cleared automatically. A failed state read/write stops the run without sending. If the WhatsApp outcome is ambiguous (for example, a timeout), the date remains reserved and the app does not retry. Check Meta delivery/status information and resolve the date's state through a deliberate operator process before considering another attempt.

This is an at-most-one **attempt** per recipient and local calendar date for runs using this repository ledger. It does not guarantee message delivery. It depends on GitHub Contents API availability, `GITHUB_TOKEN` with repository `contents: write`, and all send paths using this ledger. GitHub's API and branch protection policies can prevent the reservation commit, in which case sending fails closed. The workflow has minimal `contents: write` permission for this feature; tokens are not logged. A user with repository write access can still alter or delete the ledger. It is not a transactional external lock against runs from other repositories or other sending systems.

Dry-runs, disabled runs, and runs without current consent do not consume the slot. A rejected/failed API request after reservation does consume it to avoid blind retries.

## GitHub Actions deployment requirements

1. Push the project to a GitHub repository when ready; this audit does not publish or deploy it.
2. Configure the three WhatsApp secrets and the repository variables listed above. Set `WHATSAPP_API_VERSION` explicitly to a version supported by your Meta app.
3. Confirm the approved template, recipient's consent, Meta account permissions, and applicable message charges.
4. Keep `LIVE_SEND_ENABLED` unset or `false` while validating. The workflow's `GITHUB_TOKEN` needs the configured `contents: write` permission to commit state files.
5. Obtain live-send approval before setting `LIVE_SEND_ENABLED=true`; no live message is sent as part of this repository's tests or dry-runs.
6. Enable the workflow. Use `workflow_dispatch` for a manual run; it uses the same daily reservation as scheduled runs.

Meta may charge for WhatsApp messages under current account, market, category, and pricing rules. GitHub Actions usage limits also apply. Scheduled runs may be delayed, and inactive public repositories may have scheduled workflows disabled by GitHub. This project does not receive delivery webhooks; monitor message status through the Meta integration.

## Troubleshooting

- **No message request:** check `enabled`, consent, live-send setting, and whether today's reservation already exists.
- **Persistent state unavailable:** check Actions `contents: write` permission, branch protection, GitHub API availability, and workflow logs. The application intentionally sends nothing when it cannot reserve.
- **Missing settings:** verify secret/variable names and that the API version is explicitly set.
- **HTTP error or timeout:** verify Meta permissions, number ID, recipient eligibility, template name/language, and account limits. Errors do not include response bodies or credentials; ambiguous outcomes are not retried.
- **Accepted but not received:** API acceptance is not delivery confirmation. Check Meta message status and recipient eligibility/consent.
