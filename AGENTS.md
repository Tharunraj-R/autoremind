# AutoRemind

AutoRemind is a standalone cloud-based WhatsApp reminder automation project.

## Project objectives

- Automatically send a daily WhatsApp reminder.
- Schedule delivery for 9:00 AM Asia/Kolkata.
- Run independently of the user's laptop and phone.
- Continue until manually disabled or recipient consent is withdrawn.
- Keep the application lightweight and affordable.
- Use official WhatsApp Cloud API integration.

## Technology stack

- Python 3.12
- Requests
- Python-dotenv
- Pytest
- Meta WhatsApp Cloud API
- GitHub Actions
- GitHub Secrets
- JSON configuration

## Functional requirements

1. Daily scheduled message delivery.
2. Configurable reminder message.
3. Configurable recipient.
4. Enable and disable automation.
5. Manual execution.
6. Dry-run mode.
7. Delivery request logging.
8. API error handling.
9. Duplicate message prevention.
10. Automated unit testing.
11. Recipient consent verification.
12. Approved WhatsApp message template support.

## Default reminder

Message:
dai subscription cancel pannu da time mudiya podhu apro 11000 gali

Schedule:
Daily at 9:00 AM IST.

## Project structure

- src/main.py: Automation entry point.
- src/whatsapp.py: WhatsApp API integration.
- tests/: Automated tests.
- config.json: Non-sensitive configuration.
- .env.example: Environment variable placeholders.
- .github/workflows/reminder.yml: Cloud scheduler.
- README.md: Setup and operating instructions.
- docs/: Project documentation.

## Security rules

- Never hardcode API credentials.
- Never commit actual phone numbers or access tokens.
- Never commit .env files.
- Use GitHub Secrets for cloud credentials.
- Never expose credentials in logs.
- Use HTTPS for API communication.
- Do not bypass WhatsApp platform restrictions.
- Obtain recipient consent before sending reminders.
- Stop sending when consent is withdrawn.
- Disable live message sending by default.

## Development rules

- Keep this project separate from Shadow OS and QuantPulse.
- Do not modify files outside the AutoRemind workspace.
- Do not introduce unnecessary frameworks.
- Do not install Docker or databases.
- Use clean and modular Python code.
- Add type hints and appropriate documentation.
- Mock external API calls during testing.
- Never send real messages during automated tests.
- Do not retry ambiguous delivery failures blindly.
- Run all tests after implementation.
- Obtain user approval before live deployment.
- Document limitations and potential messaging costs.

## Definition of done

- All automated tests pass.
- Dry-run mode works.
- Credentials are protected.
- Configuration is validated.
- GitHub Actions workflow is valid.
- Manual enable and disable controls work.
- Setup instructions are complete.
- Live sending remains disabled until approved.
