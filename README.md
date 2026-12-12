# svaga-archive
## Svaga Archive для Windows

Папка `desktop/` — версия для ПК (Kotlin, Compose for Desktop). Тот же сервер и аккаунт, что у Android-приложения.
Сборка — GitHub Actions (`Build Windows`), установщик: https://github.com/SvagaGames/svaga-archive/releases/download/desktop-latest/SvagaArchive-Setup.exe

## Svaga Archive в браузере и на iPhone

Папка `docs/app/` — веб-версия (PWA): https://svagagames.github.io/svaga-archive/app/
На iPhone: открыть в Safari → «Поделиться» → «На экран «Домой»». Тот же сервер и аккаунт, что у Android и Windows.

## Разработка и проверки

- Матрица функций Android / Windows / Web / Telegram: [docs/architecture/client-feature-parity.md](docs/architecture/client-feature-parity.md).
- План и границы функциональных модулей: [docs/architecture/feature-modules.md](docs/architecture/feature-modules.md).
- Web unit, API contract и REST integration tests: `npm test`.
- Windows unit tests: `cd desktop && gradle test`.
- Android offline storage tests: `gradle testGithubDebugUnitTest`.

GitHub Actions запускает проверки автоматически при push и pull request.
