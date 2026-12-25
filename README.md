# Artel VodianoyBase

**Git-like version control for PostgreSQL schemas** — one executable jar with a GitKraken-style web UI.

[English](#english) · [Русский](#русский)

---

## English

Artel VodianoyBase keeps the history of a PostgreSQL schema **inside the database itself** (schema `_pgvc`), shows it as
a commit graph and moves changes between Dev, Stage, Prod and isolated customer sites.

### Why

- **No Docker, single JAR** — `java -jar vodianoy-base-1.10.10.jar`, the UI is built in; nothing to install on the servers.
- **GitKraken-style graph** — commits of all environments in one graph, colored badges show where every database is.
- **Captures changes from any IDE** — event triggers log the DDL of DBeaver / pgAdmin / DataGrip; a **Working Tree**
  node shows what is not committed yet, with ready UP / DOWN SQL and partial commits of selected changes. Tick changes
  one by one or drag down the checkboxes to select a range (a group header selects the whole table group); expanded
  SQL highlights changed lines and words between DOWN (old) and UP (new).
- **Transaction-safe history** — hard reset to any commit of the local history, soft reset a branch without touching
  the database, and a rollback that runs no SQL when the live schema already matches the target and its generated
  changes cancel each other out (custom data-changing SQL is never skipped). Rollback, discard and push run in one
  transaction, with `lock_timeout`, a schema check afterwards and a migration safety analyzer (locks, rewrites, data
  loss, zero-downtime patterns).
- **Offline sync** — self-registering `.sql` bundles for `psql`, and state-based `.pgsnap.json` snapshots for
  customer databases with their own history.
- **Git-like operations** — commit summary + description, rename a commit in every environment without changing its
  hash, **Amend HEAD** to add selected working-tree changes to the last commit, Revert Commit (`git revert`), a
  right-click menu on every commit; "💀 data already lost" vs "⚠️ will be lost on apply" so nobody mistakes a reset
  for a restore.
- **Real merge commits** — linking a diverged branch keeps both lines: the target gets a merge commit whose first
  parent is its previous HEAD and second parent is the chosen source commit; the graph draws both parent lines.
- **DataGrip-like connections & schema explorer** — host / port or JDBC URL, then pick the database and the schemas to
  track (`main`, `test` …); the explorer groups tables by schema (collapsible, with count and a loading skeleton).
  Changes are grouped by table across schemas, zero-downtime UP and DOWN patterns copy in one click, and there is a
  quick fix for defaults that still use the sequence of another schema after `CREATE TABLE … LIKE`.
- **PostgreSQL-aware comparison** — OIDs only within the same database (linked histories match by name), schema moves
  are `SET SCHEMA` instead of drop/create, derived FK/DEFAULT changes of a move are not reported, owned sequences and
  partitions are grouped with their table, and PostgreSQL 14–17 view deparser differences do not mark unchanged views
  as modified.
- **Workspace tabs** — group environments of one database or project under a named tab: each workspace has its own
  graph, branches, environments, diff and remembered active environment, so another database's commits never mix in.
  Create/rename tabs, move an environment to another workspace, and delete only empty workspaces. Existing environments
  without workspace metadata are adopted by the active (or Default) workspace on upgrade, so the current project is
  not lost.
- Also: N-database matrix, ignore rules, reference data (dictionary rows), Git folder export, CLI for CI/CD,
  Russian and English UI with a built-in manual (**📖 Docs**).

### Quick start

Requirements: **PostgreSQL 11+**, a **SUPERUSER** once per database to create the `_pgvc` schema and the event
triggers (afterwards an ordinary role is enough). The portable bundle includes Java; the jar needs **Java 17+**.

```bash
# download vodianoy-base-1.10.10.jar from the Releases page, or build it:
mvn clean package                        # tests + UI -> target/vodianoy-base-1.10.10.jar
java -jar target/vodianoy-base-1.10.10.jar     # then open http://localhost:8765
```

1. **Environments → Add environment** — host / port (or JDBC URL), user, password → **Load databases** → pick the
   database and tracked schemas → **Save**.
2. **Initialize version control** on the yellow bar.
3. Select the **Working Tree** node → **Commit Changes** ("Baseline").

The build needs network access for Maven and npm (the frontend-maven-plugin downloads Node itself). Tests against a
real database run when `PGVC_TEST_JDBC_URL` is set. Options: `--server.port=…`, `--server.address=…` (default
`127.0.0.1`), `--pgvc.environments-file=…` (explicit custom path; connections and passwords are stored in plain text),
`--pgvc.open-browser=false` (disable opening the browser on a headless server). On a normal desktop start the default
browser opens the UI URL automatically, using the actual port.

The environments file is per user, not in the working directory by default: Windows
`%LOCALAPPDATA%\Artel\VodianoyBase\pgvc-environments.json`, Linux
`${XDG_CONFIG_HOME:-~/.config}/artel/vodianoy-base/pgvc-environments.json`, macOS
`~/Library/Application Support/Artel/VodianoyBase/pgvc-environments.json`. `pgvc-settings.json` is stored next to it.
On Linux the state/log directory follows `XDG_STATE_HOME` (`~/.local/state/artel/vodianoy-base/` by default) and the
cache directory follows `XDG_CACHE_HOME` (`~/.cache/artel/vodianoy-base/` by default). On first start after the
upgrade, old files from the working directory or the old portable folder are moved to the per-user directory only if
the target file does not exist yet; an explicit `--pgvc.environments-file=…` keeps the custom/portable location.

### Portable bundle (no Java needed)

GitHub Releases also contain archives with a bundled Java runtime — the machine **does not need JRE/JDK installed**:

- **Windows:** `vodianoy-base-1.10.10-windows-x64.zip` → extract → run `VodianoyBase.exe` (keep the console window open);
- **Linux:** `vodianoy-base-1.10.10-linux-x64.tar.gz` → extract → run `bin/VodianoyBase`;
- **macOS:** `vodianoy-base-1.10.10-macos-<arch>.tar.gz` → extract → open `VodianoyBase.app`.

The browser opens http://localhost:8765 automatically; if it did not, open the URL manually. The portable bundle uses
the same per-user configuration path as the regular jar; pass `--pgvc.environments-file=…` to keep a custom/portable
file. An old `pgvc-environments.json` / `pgvc-settings.json` next to the old portable launcher is migrated on first
start if the new target does not exist. The regular jar remains available for machines with Java 17+. The bundles are
not code-signed yet: Windows SmartScreen / macOS Gatekeeper may ask for confirmation. To build a bundle locally (needs
JDK 17+ with `jpackage`): `mvn -DskipTests package` then `node .github/scripts/build-portable.mjs`.

Every release also ships `artel-manifest.json` with the artifact URLs, sizes and SHA-256 digests for Artel Launcher,
plus a `.sha256` file next to every download.

### Documentation

| Document | Contents |
|---|---|
| [docs/MANUAL_EN.md](docs/MANUAL_EN.md) | user & architecture manual: `_pgvc` and event triggers, Workflow A / B, discard, branches and rollback, the three ways to ship changes to a customer, troubleshooting |
| [docs/MANUAL_RU.md](docs/MANUAL_RU.md) | the same in Russian |
| [docs/TECHNICAL.ru.md](docs/TECHNICAL.ru.md) | technical reference (Russian): REST API, formats, diff engine, safety analyzer, CLI, step history |
| **📖 Docs** in the UI | the manual inside the application (works offline, RU / EN) |

### License

[Apache License 2.0](LICENSE) — Copyright 2026 NoProblem2000. See also [NOTICE](NOTICE).

---

## Русский

Artel VodianoyBase хранит историю схемы PostgreSQL **в самой базе** (схема `_pgvc`), показывает её графом коммитов и
переносит изменения между Dev, Stage, Prod и изолированными площадками заказчиков.

### Преимущества

- **Без Docker, один JAR** — `java -jar vodianoy-base-1.10.10.jar`, интерфейс встроен; на серверы ничего не ставится.
- **Граф в стиле GitKraken** — коммиты всех окружений в одном графе, цветные бейджи показывают, где каждая база.
- **Изменения из любой IDE** — event triggers записывают DDL из DBeaver / pgAdmin / DataGrip; узел **Working Tree**
  показывает незакоммиченное с готовыми UP / DOWN SQL и позволяет закоммитить только выбранные изменения. Галочки
  можно отмечать по одной или вести вниз зажатой мышью (заголовок группы выбирает всю таблицу); в раскрытом SQL
  подсвечены изменённые строки и слова между DOWN (было) и UP (стало).
- **Транзакционно безопасная история** — жёсткий сброс к любому коммиту локальной истории, перенос ветки без
  изменения БД и откат, который не выполняет SQL, если живая схема уже совпадает с целью, а сгенерированные
  изменения взаимно погашены (пользовательский SQL с данными не пропускается). Откат, сброс и push — одна транзакция,
  `lock_timeout`, проверка схемы после и анализатор безопасности (блокировки, перезапись, потеря данных, шаблоны без
  простоя).
- **Офлайн-синхронизация** — саморегистрирующиеся `.sql`-пакеты для `psql` и слепки `.pgsnap.json` для баз
  заказчиков со своей историей.
- **Операции как в Git** — сообщение и описание коммита, переименование коммита во всех окружениях без смены его
  хеша, **Amend HEAD** для добавления выбранных изменений в последний коммит, обращение коммита (`git revert`), меню
  по правому клику; «💀 данные уже утеряны» и «⚠️ потеря данных при накате», чтобы сброс не путали с восстановлением.
- **Настоящие merge-коммиты** — привязка разошедшейся ветки сохраняет обе линии: у цели появляется merge-коммит, чей
  первый родитель — её прежний HEAD, а второй — выбранный коммит источника; граф рисует обе линии родителей.
- **Подключения как в DataGrip и обозреватель схемы** — хост / порт или JDBC URL, затем выбор базы и отслеживаемых
  схем (`main`, `test` …); в обозревателе таблицы сгруппированы по схемам (сворачиваются, со счётчиком и
  заглушкой загрузки). Изменения группируются по таблицам во всех схемах, безопасные шаблоны UP и DOWN копируются в
  один клик, есть быстрое исправление `DEFAULT` с последовательностью чужой схемы после `CREATE TABLE … LIKE`.
- **Сравнение с учётом PostgreSQL** — OID сравниваются только внутри одной базы (в связанной истории — по именам),
  перенос схемы — это `SET SCHEMA`, а не drop/create, производные FK/DEFAULT от переноса не показываются, sequence и
  партиции группируются со своей таблицей, а косметика deparser представлений PostgreSQL 14–17 не делает
  неизменённые view изменёнными.
- **Вкладки workspace** — объединяют окружения одной базы или проекта под именованной вкладкой: у каждого workspace
  свой граф, ветки, окружения, список изменений и запомненное активное окружение, поэтому коммиты другой базы
  никогда не смешиваются с ними. Вкладки можно создавать и переименовывать, окружение — переносить в другой
  workspace, а удалять — только пустые workspace. Окружения без workspace-метаданных при обновлении подхватываются
  активным (или Default) workspace, поэтому текущий проект не теряется.
- А также: матрица N баз, правила игнорирования, справочники (строки таблиц), экспорт в Git-папку, CLI для CI/CD,
  интерфейс на русском и английском со встроенным руководством (**📖 Руководство**).

### Быстрый старт

Требования: **PostgreSQL 11+**, один раз на базу — **SUPERUSER** для создания схемы `_pgvc` и event triggers (дальше
достаточно обычной роли). В portable-сборке Java уже есть; обычному jar нужна **Java 17+**.

```bash
# скачайте vodianoy-base-1.10.10.jar со страницы Releases или соберите:
mvn clean package                        # тесты + интерфейс -> target/vodianoy-base-1.10.10.jar
java -jar target/vodianoy-base-1.10.10.jar     # затем откройте http://localhost:8765
```

1. **Окружения → Добавить окружение** — хост / порт (или JDBC URL), пользователь, пароль → **Загрузить список БД** →
   выбрать базу и отслеживаемые схемы → **Сохранить**.
2. На жёлтой полосе — **Подключить контроль версий**.
3. Выберите узел **Незакоммиченные изменения (Working Tree)** → **Закоммитить изменения** («Baseline»).

Для сборки нужен доступ к Maven и npm (frontend-maven-plugin сам скачивает Node). Тесты на реальной базе
выполняются, если задан `PGVC_TEST_JDBC_URL`. Параметры: `--server.port=…`, `--server.address=…` (по умолчанию
`127.0.0.1`), `--pgvc.environments-file=…` (явный кастомный путь; подключения и пароли хранятся открытым текстом),
`--pgvc.open-browser=false` (не открывать браузер на headless-сервере). При обычном запуске на рабочем столе
браузер по умолчанию сам открывает URL интерфейса с фактическим портом.

Файл окружений хранится у пользователя, а не в рабочей папке по умолчанию: Windows
`%LOCALAPPDATA%\Artel\VodianoyBase\pgvc-environments.json`, Linux
`${XDG_CONFIG_HOME:-~/.config}/artel/vodianoy-base/pgvc-environments.json`, macOS
`~/Library/Application Support/Artel/VodianoyBase/pgvc-environments.json`. `pgvc-settings.json` лежит рядом с ним.
В Linux каталог состояния/логов следует `XDG_STATE_HOME` (по умолчанию `~/.local/state/artel/vodianoy-base/`), а
кэш — `XDG_CACHE_HOME` (по умолчанию `~/.cache/artel/vodianoy-base/`). При первом запуске после обновления старые
файлы из рабочей папки или старой portable-папки переносятся в пользовательский каталог, только если целевого файла
ещё нет; явный `--pgvc.environments-file=…` сохраняет кастомный/portable путь.

### Portable-сборка (Java не нужна)

В GitHub Releases также лежат архивы со встроенной Java — на машине **не нужно устанавливать JRE/JDK**:

- **Windows:** `vodianoy-base-1.10.10-windows-x64.zip` → распакуйте → запустите `VodianoyBase.exe` (окно консоли не
  закрывайте);
- **Linux:** `vodianoy-base-1.10.10-linux-x64.tar.gz` → распакуйте → запустите `bin/VodianoyBase`;
- **macOS:** `vodianoy-base-1.10.10-macos-<arch>.tar.gz` → распакуйте → откройте `VodianoyBase.app`.

Браузер откроет http://localhost:8765 автоматически; если этого не произошло, откройте адрес вручную. Portable-сборка
использует тот же пользовательский путь конфигурации, что и обычный jar; для кастомного/portable файла передайте
`--pgvc.environments-file=…`. Старые `pgvc-environments.json` / `pgvc-settings.json` рядом со старым portable-лаунчером
переносятся при первом запуске, если нового файла ещё нет. Обычный jar остаётся для машин с Java 17+. Сборки пока не
подписаны кодом: SmartScreen / Gatekeeper может попросить подтверждение. Чтобы собрать portable-версию локально
(нужен JDK 17+ с `jpackage`): `mvn -DskipTests package`, затем `node .github/scripts/build-portable.mjs`.

Каждый релиз также содержит `artel-manifest.json` с URL, размерами и SHA-256 артефактов для Artel Launcher и файл
`.sha256` рядом с каждой загрузкой.

### Документация

| Документ | Содержание |
|---|---|
| [docs/MANUAL_RU.md](docs/MANUAL_RU.md) | руководство пользователя и архитектора: `_pgvc` и event triggers, Workflow A / B, сброс изменений, ветки и откат, три способа переноса изменений к заказчику, troubleshooting |
| [docs/MANUAL_EN.md](docs/MANUAL_EN.md) | то же на английском |
| [docs/TECHNICAL.ru.md](docs/TECHNICAL.ru.md) | техническая справка: REST API, форматы, Diff Engine, анализатор безопасности, CLI, история шагов |
| **📖 Руководство** в интерфейсе | руководство внутри приложения (работает без интернета, RU / EN) |

### Лицензия

[Apache License 2.0](LICENSE) — Copyright 2026 NoProblem2000. См. также [NOTICE](NOTICE).
