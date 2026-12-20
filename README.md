# Симуляция лифтов на Java

Консольное приложение на Java 17 без сторонних runtime-зависимостей. Программа моделирует работу нескольких лифтов в многоэтажном доме: каждый лифт крутится в отдельном потоке, заявки от пассажиров приходят с разбросом по времени, диспетчер оценивает кабины по алгоритму LOOK с учетом загрузки, числа остановок и возможного перегруза, а при посадке проверяется лимит по весу.

## Структура проекта

- `ru.danis.elevator.model` - настройки запуска (`SimulationConfig`), заявка пассажира (`PassengerRequest`), направления и состояния (`Direction`, `ElevatorState`), снимок состояния кабины (`ElevatorSnapshot`).
- `ru.danis.elevator.core` - очереди вызовов по этажам (`FloorCallBoard`), логика кабины с проверкой веса и выбором хода (`ElevatorCabin`), интерфейс событий (`SimulationEventListener`).
- `ru.danis.elevator.engine` - интерфейс и реализация диспетчера (`DispatchStrategy`, `OptimalLookDispatcher`), поток лифта (`ElevatorWorker`), генератор вызовов (`PassengerGenerator`) и общий цикл работы (`BuildingSimulation`).
- `ru.danis.elevator.report` - сбор статистики (`SimulationMetrics`), текстовый отчет (`SimulationReport`) и вывод событий в консоль (`ConsoleTraceListener`).
- `ru.danis.elevator.Main` - точка входа, разбор аргументов командной строки и диалоговый режим.

## Сборка и тесты

Понадобится JDK 17 или новее. Проект собирается и тестируется через Maven Wrapper:

```bash
# Windows:
.\mvnw.cmd test package

# Linux / macOS:
./mvnw test package
```

## Запуск

```bash
# Ввод параметров с клавиатуры:
java -jar target/elevator-simulation-1.0.0.jar

# Запуск с аргументами (Linux / macOS / Git Bash; для cmd и PowerShell запишите команду в одну строку без "\"):
java -jar target/elevator-simulation-1.0.0.jar \
  --floors 12 \
  --elevators 3 \
  --capacities 450,630,800 \
  --passengers 40 \
  --min-interval 50 \
  --max-interval 180 \
  --min-weight 50 \
  --max-weight 115 \
  --travel-ms 80 \
  --door-ms 60 \
  --seed 42 \
  --trace \
  --report reports/report.txt
```

В Windows перед запуском желательно переключить консоль в UTF-8 (`chcp 65001`), чтобы кириллица в отчете и логах выводилась без искажений.

### Параметры командной строки

- `--floors <n>` - число этажей (от 2)
- `--elevators <n>` - число лифтов (от 1)
- `--capacities <list>` - лимит веса в кг (одно число для всех или список через запятую ровно по числу лифтов; по умолчанию лифтов 3)
- `--passengers <n>` - сколько вызовов сгенерировать
- `--min-interval <ms>` / `--max-interval <ms>` - пауза между вызовами в мс
- `--min-weight <kg>` / `--max-weight <kg>` - разброс веса пассажиров в кг
- `--travel-ms <ms>` - время хода на один этаж в мс
- `--door-ms <ms>` - время полного цикла дверей в мс (открытие, посадка и закрытие)
- `--seed <n>` - seed для генератора случайных чисел
- `--trace` - печать событий по мере выполнения
- `--report <path>` - запись итогового отчета в файл
- `--interactive`, `-i` - запрос параметров через консоль (перекрывает настройки симуляции и `--trace` из аргументов)
- `--help`, `-h` - вывод справки по параметрам

## Распределение работы

- Даниил Егоров - пакеты `model` и `core` (`FloorCallBoard`, `ElevatorCabin`, `SimulationEventListener`), настройка Maven, тесты ядра (`CoreDomainTest`), исправления по многопоточности и `README.md`.
- Егор Глазов - `DispatchStrategy`, `OptimalLookDispatcher`, `ElevatorWorker`, `PassengerGenerator`, `BuildingSimulation` и тесты движка (`EngineSimulationTest`).
- Максим Жулин - `SimulationMetrics`, `SimulationReport`, `ConsoleTraceListener`, `Main` и интеграционные тесты (`IntegrationSimulationTest`).
