# MI-FE-Compat

**NeoForge мод-патч для Modern Industrialization**

Решает проблему: FE-источники (генераторы, батареи из других модов) **не могут подавать энергию** в MI-сети.

---

## Проблема

MI умеет:
- ✅ Отдавать EU → конвертировать в FE → заряжать FE-устройства
- ❌ Принимать FE от генераторов других модов

Причина — в `EnergyApi.init()` при `bidirectionalEnergyCompat=false` регистрируется
`InsertOnlyExternalStorage`, которая насильно обнуляет `extract()`.
При `bidirectionalEnergyCompat=true` двусторонняя связь есть, но тогда MI-аккумуляторы
начинают «вытекать» в FE-сеть в обратном направлении.

---

## Решение

Мод через **Mixin** перехватывает `EnergyApi.init` (`@Inject AT="TAIL"`) и
дополнительно регистрирует `EnergyApi.SIDED` / `EnergyApi.ITEM` провайдеры,
которые:

1. Проверяют, что блок **не является** нативным MI-устройством.
2. Запрашивают у блока `ILongEnergyStorage` (GrandPower/FE-совместимый).
3. Оборачивают его в `FESourceToMIBridge` — реализацию `MIEnergyStorage`,
   которая конвертирует FE→EU и позволяет MI-сети тянуть энергию из источника.

```
FE-генератор ──ILongEnergyStorage──► FESourceToMIBridge ──MIEnergyStorage──► MI-кабель ──► MI-машины
```

---

## Конфигурация (`config/mi_fe_compat-server.toml`)

| Параметр | По умолчанию | Описание |
|---|---|---|
| `fePerEu` | `4` | FE на 1 EU. Должно совпадать с `forgeEnergyPerEu` в MI-конфиге |
| `bidirectional` | `false` | `true` = FE-батареи тоже могут тянуть EU из MI-хранилищ |

---

## Сборка

```bash
# Нужен JDK 21, Gradle 8+
./gradlew build
# jar будет в build/libs/mi-fe-compat-1.0.0.jar
```

Перед сборкой замените в `build.gradle` версию NeoForge и добавьте зависимости MI и GrandPower
(через Maven или локальные jar).

---

## Архитектура кода

```
src/main/java/dev/mifecompat/
├── MIFECompat.java              — @Mod точка входа, регистрирует конфиг
├── MIFECompatConfig.java        — NeoForge ModConfigSpec (fePerEu, bidirectional)
├── compat/
│   └── FESourceToMIBridge.java  — MIEnergyStorage-обёртка вокруг FE-источника
└── mixin/
    └── MixinEnergyApi.java      — @Inject TAIL в EnergyApi.init
```

### Почему Mixin, а не Event?

`EnergyApi.init` принимает `Block[] allBlocks` — полный список MI-блоков на момент регистрации.
Capability-провайдеры нужно регистрировать именно для этого набора блоков.
Без Mixin-доступа к этому параметру пришлось бы либо хардкодить блоки,
либо регистрировать провайдеры для `Block.class` (дорого).

---

## Совместимость

Проверено концептуально с архитектурой MI 1.7.x + NeoForge 21.1.x.
При обновлении MI убедитесь, что сигнатура `EnergyApi.init` не изменилась.
