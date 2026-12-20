# Симуляция лифтов на Java

Консольное приложение на Java 17 без сторонних runtime-зависимостей. Программа моделирует работу нескольких лифтов в многоэтажном доме: каждый лифт крутится в отдельном потоке, заявки от пассажиров приходят с разбросом по времени, диспетчер подбирает ближайшую подходящую кабину по алгоритму LOOK, а при посадке проверяется лимит по весу.

## Структура проекта

- `ru.danis.elevator.model` - настройки запуска (`SimulationConfig`), заявка пассажира (`PassengerRequest`), направления и состояния (`Direction`, `ElevatorState`), снимок состояния кабины (`ElevatorSnapshot`).
- `ru.danis.elevator.core` - очереди вызовов по этажам (`FloorCallBoard`), логика кабины с проверкой веса и выбором хода (`ElevatorCabin`), интерфейс событий (`SimulationEventListener`).
- `ru.danis.elevator.engine` - диспетчер (`OptimalLookDispatcher`), поток лифта (`ElevatorWorker`), генератор вызовов (`PassengerGenerator`) и общий цикл работы (`BuildingSimulation`).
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

# Запуск с аргументами:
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

### Параметры командной строки

- `--floors <n>` - число этажей (от 2)
- `--elevators <n>` - число лифтов (от 1)
- `--capacities <list>` - лимит веса в кг (одно значение для всех или через запятую для каждого лифта)
- `--passengers <n>` - сколько вызовов сгенерировать
- `--min-interval <ms>` / `--max-interval <ms>` - пауза между вызовами в мс
- `--min-weight <kg>` / `--max-weight <kg>` - разброс веса пассажиров в кг
- `--travel-ms <ms>` - время хода на один этаж в мс
- `--door-ms <ms>` - время на открытие и закрытие дверей в мс
- `--seed <n>` - seed для генератора случайных чисел
- `--trace` - печать событий по мере выполнения
- `--report <path>` - запись итогового отчета в файл
- `--interactive` - запрос параметров через консоль

## Распределение работы

- Даниил Егоров - модели, `SimulationConfig`, `FloorCallBoard`, `ElevatorCabin`, `SimulationEventListener`, настройка Maven и тесты ядра (`CoreDomainTest`).
- Егор Глазов - `OptimalLookDispatcher`, `ElevatorWorker`, `PassengerGenerator`, `BuildingSimulation` и тесты движка (`EngineSimulationTest`).
- Максим Жулин - `SimulationMetrics`, `SimulationReport`, `ConsoleTraceListener`, `Main` и интеграционные тесты (`IntegrationSimulationTest`).
