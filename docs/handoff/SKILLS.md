# Навыки штаба (уроки сессий 24-27.11.2026)
Читать перед любой работой. Формат: симптом -> правило -> проверка.

1. Память в репозитории, не в чате. Симptom: задача/долг теряется при смене модели. Правило: реестр + DEBTS.md + журнал — единственный авторитет; чат не источник состояния. Проверка: audit_ids.py / validate.py.
2. Сначала чтение, потом патч. Симptom: выдуманный якорь (get_stage, CONVEYOR.md). Правило: grep/Read файла до правки; якорь копируется из вывода, не из памяти. Проверка: патч печатает OK/НЕ НАЙДЕНО, не молчит.
3. Скрипт правки реестра: py_compile ДО запуска; from datetime import datetime (не import datetime); here-string @'...'@; не вставлять f-строки внутрь @"..."@. Проверка: python -m py_compile, exit 0.
4. Статус только с диффом и pr_number. Симptom: ложный TESTS_PASSED (А44). Правило: массовые правки статусов запрещены; закрытие = коммит с работой + PR. Проверка: validate + дифф PR.
5. Git-гигиена. Ветка на изменение; журнал переносить cherry-pick; после squash-слиния git reset --hard origin/main; case-only rename на Windows в два шага (X -> X_tmp -> x). Проверка: git status чисто, main == origin/main.
6. Пути: один конфиг tools/paths.py; игра != дамп (games\Anomaly vs dumps\stalker_dump); grep ловит оба стиля слэшей, экранированные \\ и голые имена папок. Проверка: grep вне конфига пуст.
7. Ворота: validate / check_links / check_deps / gen.py --check; smoke мира = tools/ci/e1_11_smoke.sh (не tools/thezone). Проверка: все exit 0.
8. Один ход = один блок команд с явным критерием готовности. Долги вести файлом DEBTS.md, не пересказывать список в чате. Проверка: пункт доски закрыт коммитом.
9. Честность объёма: не подменять вопрос (папки -> дубли); не заявлять «закрыто» без диффа; признавать повторные ошибки и вводить правило-предохранитель. Проверка: ревьюер сверяет заявление и дифф.

10. Воспроизводи вызов как в CI: дашборд собирается 'python3 -I tools/dashboard/build.py _site'; флаг -I не добавляет каталог скрипта в sys.path, поэтому локальные соседние модули импортируются через явную вставку пути. Проверка: python -I tools/dashboard/build.py _site без traceback.


11. dashboard.yml на pull_request_target собирает код BASE (main), не ветки PR. PR с фиксом дашборда показывает красный dashboard до слияния; зелёность оценивать после merge или run по main. Локальная проверка: python -I tools/dashboard/build.py _site.


12. Красная локальная сборка = стоп: не делать git add/commit/merge, пока команда не отработала без traceback. Проверять вывод и 0 перед коммитом; CI-ворота не заменяют локальный прогон тем же вызовом.


13. Запуск агента: сначала cd в репозиторий или worktree (из C:\MineStalker агент не видит QWEN.md и получает автоисполнение над миром и дампами). Headless -p молчит до итогового ответа — для наблюдения интерактивный режим. Проверка: git branch --show-current перед запуском.
14. Один агент = одна папка; второй исполнитель — только отдельный worktree. Простой сессии лимит не тратит, но фоновые субагенты тратят: закрывать через /exit. Проверка: Get-Process node перед новым запуском.
15. Модель по роли: реализация — max, разведка и ревью — flash. Главный расход — сессия, которая прочитала всё и ничего не записала; давать точный чек-лист остатка. Проверка: usage/token-usage-*.jsonl.
16. Состояние ветки проверять командами git log <branch> и git reflog, а не памятью о прошлом выводе: устаревший снимок приводит к ложному заявлению «работа потеряна». Проверка: перед любым выводом о потере работы — свежий git log и reflog.

18. Окно недельного лимита Qwen — пятница-пятница; в текущую неделю входят сессии с 27.11. Расход считать tools/usage_week.py <дата-старта>, не по одному дню и не по всей истории месяца. Проверка: сумма недели совпадает с показаниями лимита.


20. Счётчик расхода читать по ТЕКУЩЕЙ неделе: usage_week.py без даты сам берёт границу пятницы и все месячные файлы; перед карточкой --mark, после отчёта --delta. Зашитая дата или один месяц дают прошлую неделю и ложный ноль. Проверка: сумма недели совпадает с дашбордом подписки.


21. Windows: python может упираться в заглушку Microsoft Store (WindowsApps\python.exe) — она печатает 'Python' и молча ничего не делает; py_compile при этом тоже пустой. Лечение: настоящий интерпретатор первым в PATH (C:\Users\vladi\AppData\Local\Python\bin;C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot\bin;C:\WINDOWS\system32;C:\WINDOWS;C:\WINDOWS\System32\Wbem;C:\WINDOWS\System32\WindowsPowerShell\v1.0\;C:\WINDOWS\System32\OpenSSH\;C:\Program Files\Git\cmd;C:\Program Files\GitHub CLI\;C:\Program Files\nodejs\;C:\Program Files\dotnet\;C:\Users\vladi\AppData\Local\qwen-code\bin;C:\Users\vladi\AppData\Local\Microsoft\WindowsApps;C:\Users\vladi\AppData\Local\GitHubDesktop\bin;C:\Users\vladi\AppData\Local\Python\bin;C:\Users\vladi\AppData\Local\Programs\Microsoft VS Code\bin;C:\Users\vladi\AppData\Local\GitHubCopilotCLI\;C:\Users\vladi\AppData\Local\Programs\Microsoft VS Code\bin\copilot-shim;C:\Users\vladi\AppData\Roaming\npm;C:\Users\vladi\.dotnet\tools = 'C:\Users\vladi\AppData\Local\Python\bin;' + C:\Users\vladi\AppData\Local\Python\bin;C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot\bin;C:\WINDOWS\system32;C:\WINDOWS;C:\WINDOWS\System32\Wbem;C:\WINDOWS\System32\WindowsPowerShell\v1.0\;C:\WINDOWS\System32\OpenSSH\;C:\Program Files\Git\cmd;C:\Program Files\GitHub CLI\;C:\Program Files\nodejs\;C:\Program Files\dotnet\;C:\Users\vladi\AppData\Local\qwen-code\bin;C:\Users\vladi\AppData\Local\Microsoft\WindowsApps;C:\Users\vladi\AppData\Local\GitHubDesktop\bin;C:\Users\vladi\AppData\Local\Python\bin;C:\Users\vladi\AppData\Local\Programs\Microsoft VS Code\bin;C:\Users\vladi\AppData\Local\GitHubCopilotCLI\;C:\Users\vladi\AppData\Local\Programs\Microsoft VS Code\bin\copilot-shim;C:\Users\vladi\AppData\Roaming\npm;C:\Users\vladi\.dotnet\tools) либо вызов py -3. Проверка перед любой работой: python --version отвечает версией, а не словом 'Python'.

