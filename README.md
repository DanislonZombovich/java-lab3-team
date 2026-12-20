# Многопоточная симуляция работы лифтов (Java)

Консольное приложение на Java 17+ (без внешних runtime-зависимостей), моделирующее работу `M` лифтов в здании с `N` этажами. Каждый лифт работает в отдельном потоке, вызовы пассажиров поступают через случайные интервалы времени, диспетчер оптимально распределяет заявки для минимизации времени ожидания, поддерживаются попутные остановки и строгий контроль суммарного веса перед закрытием дверей.

## Архитектура

- `ru.danis.elevator.model` — конфигурация (`SimulationConfig`), заявки пассажиров (`PassengerRequest`), состояния (`Direction`, `ElevatorState`) и неизменяемые снимки кабин (`ElevatorSnapshot`).
- `ru.danis.elevator.core` — потокобезопасное поэтажное табло вызовов (`FloorCallBoard`), модель кабины с контролем грузоподъёмности и выбором направления LOOK (`ElevatorCabin`), интерфейс наблюдателя (`SimulationEventListener`).
- `ru.danis.elevator.engine` — оптимальный диспетчер (`OptimalLookDispatcher`), рабочий поток лифта (`ElevatorWorker`), поток-генератор заявок (`PassengerGenerator`) и координатор симуляции (`BuildingSimulation`).
- `ru.danis.elevator.report` — потокобезопасные метрики (`SimulationMetrics`), форматирование отчёта (`SimulationReport`), консольный трассировщик (`ConsoleTraceListener`).
- `ru.danis.elevator.Main` — интерактивный режим и CLI-флаги.

## Сборка и тесты

Требуется установленная JDK 17+. Для сборки и прогона всех JUnit 5 тестов используется встроенный Maven Wrapper:

```bash
# Windows:
.\mvnw.cmd test package

# Linux / macOS:
./mvnw test package
```

## Запуск

```bash
# Интерактивный ввод параметров:
java -jar target/elevator-simulation-1.0.0.jar

# Пакетный запуск с параметрами:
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

### Флаги CLI

- `--floors <n>` — количество этажей (`>= 2`)
- `--elevators <n>` — количество лифтов (`>= 1`)
- `--capacities <list>` — грузоподъёмность в кг (одно число для всех или список через запятую для каждого лифта)
- `--passengers <n>` — количество генерируемых вызовов
- `--min-interval <ms>` / `--max-interval <ms>` — интервал между вызовами
- `--min-weight <kg>` / `--max-weight <kg>` — диапазон веса пассажиров
- `--travel-ms <ms>` — время проезда одного этажа
- `--door-ms <ms>` — длительность цикла открытия/посадки/закрытия дверей
- `--seed <n>` — зерно генератора случайных чисел
- `--trace` — вывод пошаговой многопоточной трассировки событий
- `--report <path>` — сохранение итогового отчёта в файл
- `--interactive` — запуск интерактивного мастера ввода параметров

## Участники

- **Даниил Егоров** — конфигурация, модели предметной области, `FloorCallBoard`, `ElevatorCabin`, `SimulationEventListener`, Maven-инфраструктура и модульные тесты ядра (`CoreDomainTest`).
- **Егор Глазов** — `OptimalLookDispatcher`, многопоточный `ElevatorWorker`, `PassengerGenerator`, `BuildingSimulation` и тесты движка (`EngineSimulationTest`).
- **Максим Жулин** — `SimulationMetrics`, `SimulationReport`, `ConsoleTraceListener`, `Main` (CLI и интерактивный режим) и интеграционные тесты (`IntegrationSimulationTest`).
