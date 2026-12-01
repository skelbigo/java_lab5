# Лабораторна робота №5 - Інтероперабельність Java 25 та Kotlin

**Дисципліна** - Технології розробки на платформі Java

**Група** - ІА-42

**Варіант 0** - Мультивалютний банківський агрегатор та оцінка ризиків

## Розрахунок варіанта

Номер у списку групи - **9**. За формулою `V = N mod 3` отримуємо `V = 9 mod 3 = 0`.

## Мета роботи

Налаштувати спільну збірку Java та Kotlin, передати Java records через межу мов і реалізувати пакетну конвертацію валют на Kotlin-корутинах, які працюють на віртуальних потоках Java. Асинхронний Kotlin-сервіс доступний Java-клієнту через `CompletableFuture`.

## Як працює програма

1. Java-клієнт створює заявки `ConversionRequest`. Компактний конструктор перевіряє наявність валют і додатність суми. Модель `RateFeePolicy` перевіряє, що комісія визначена та є невід’ємною.
2. `JavaRateRepository` зберігає тестові курси в незмінній мапі. `findExchangeRate()` імітує блокуючий доступ до бази через `Thread.sleep()` протягом 150–250 мс і повертає `null` для невідомої пари.
3. Kotlin-сервіс `CurrencyRiskProcessor` у межах `coroutineScope` запускає один `async(loomDispatcher)` на заявку. Диспетчер створено через `Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()`.
4. Оператор Елвіса `?:` підставляє резервний курс замість відсутнього. Результат обчислюється як `amount × rate × (1 + feePercent)` за допомогою `BigDecimal` і без проміжного округлення. Як задано у варіанті, комісія становить 1% для обох рівнів, а ознака `isVip` відображає рівень клієнта.
5. `awaitAll()` повертає результати в порядку поданих заявок. `runInterruptible` передає скасування корутини блокуючому виклику репозиторію. Java-клієнт закриває процесор через `try-with-resources`, а Kotlin-клієнт через `use`.

## Контракт між Java та Kotlin

| Компонент | Що перевіряємо |
| --- | --- |
| `package-info.java` і `JavaRateRepository` | `@NullMarked` задає типовий контракт пакету. `@Nullable` позначає можливу відсутність курсу. Kotlin компілює JSpecify в режимі `strict`. |
| `CurrencyRiskProcessor` | Java викликає метод об’єкта `processor.convertBatchAsync(requests)` або статичний фасад `CurrencyRiskProcessor.convertBatchAsync(processor, requests)`. `@JvmStatic` експортує статичний метод, а `@JvmOverloads` генерує перевантаження для пропущених `fallbackRate = 1` і `clientTier = "STANDARD"`. Статичний фасад використовує вже створений процесор і його диспетчер. |
| `@Throws(IllegalArgumentException::class)` | Оголошує виняток у Java-сигнатурі. Нульовий або від’ємний резервний курс спричиняє `IllegalArgumentException` ще до запуску корутин. Помилка репозиторію після запуску завершує `CompletableFuture` винятком. |
| `RepositoryExtensions.kt` | У Kotlin викликається `repository.formattedHeader()`. `@file:JvmName` задає ім’я JVM-класу для виклику з Java як `RateRepositoryExtensionsKt.formattedHeader(repository)`. |
| `HybridApp` | Java-клієнт у пакеті `ua.kpi.comsys.java` викликає extension і фасад Kotlin. Приклад використовує відому й невідому валютні пари. |

## Структура

```text
src/
├── main/
│   ├── java/ua/kpi/comsys/java/HybridApp.java
│   ├── java/ua/kpi/comsys/polyglot/java/
│   │   ├── ConversionRequest.java
│   │   ├── JavaRateRepository.java
│   │   ├── RateFeePolicy.java
│   │   └── package-info.java
│   └── kotlin/ua/kpi/comsys/polyglot/kotlin/
│       ├── CurrencyRiskProcessor.kt
│       └── RepositoryExtensions.kt
└── test/
    ├── java/ua/kpi/comsys/polyglot/JavaInteropTest.java
    └── kotlin/ua/kpi/comsys/polyglot/CurrencyRiskProcessorTest.kt
```

## Збірка і запуск

Використовуються **JDK 25**, **Gradle Wrapper 9.2.0**, **Kotlin/JVM 2.3.21**, **kotlinx.coroutines 1.10.2**, **JSpecify 1.0.0** та **JUnit 5**. Версії плагіна й бібліотек задані в `gradle/libs.versions.toml`. Для Java налаштовано `release = 25`, для Kotlin — `jvmTarget = JVM_25`. [Сумісність Kotlin Gradle Plugin](https://kotlinlang.org/docs/gradle-configure-project.html)

В IntelliJ IDEA відкрий `lab5` як Gradle-проєкт із **JDK 25** і запусти `HybridApp.main()`. Тести можна запустити з класів `JavaInteropTest` і `CurrencyRiskProcessorTest` або через завдання Gradle `test`.

У терміналі з кореня проєкту:

```bash
./gradlew clean build
./gradlew run
```

Щоб виконати лише тести, запусти `./gradlew test`. На macOS з кількома JDK вибери Java 25 командою `export JAVA_HOME=$(/usr/libexec/java_home -v 25)`. У Windows використовуй `gradlew.bat`.

Приклад виводу:

```text
=== Java 25 - Kotlin Polyglot Interop Application ===
Extension result: [PROVIDER: FX-RISK-25]
Processed result (default fallback 1): [92.9200, 50.50]
Processed result (custom fallback 2.50, VIP): [92.9200, 126.2500]
```

## Перевірка байткоду й ABI

Після збірки виконай:

```bash
javap -v build/classes/kotlin/main/ua/kpi/comsys/polyglot/kotlin/*.class | grep 'major version'
javap -v build/classes/java/main/ua/kpi/comsys/java/HybridApp.class | grep 'major version'
javap -classpath build/classes/kotlin/main ua.kpi.comsys.polyglot.kotlin.CurrencyRiskProcessor
```

Під час перевірки всі 12 основних класів Java та Kotlin мали `major version: 69`, що відповідає Java 25. Третя команда показує статичні та об’єктні перевантаження `convertBatchAsync`, тип повернення `CompletableFuture<List<BigDecimal>>` і оголошений `IllegalArgumentException`.

## Перевірка null-safety та паралельності

У `CurrencyRiskProcessor.kt` локальна змінна `rate` має тип `BigDecimal`, а результат Java-методу — `BigDecimal?`. У тимчасовій копії після видалення `?: fallbackRate` команда `./gradlew compileKotlin` завершилася з помилкою `Return type mismatch: expected 'BigDecimal', actual 'BigDecimal?'.` [Підтримка JSpecify в Kotlin](https://kotlinlang.org/docs/java-interop.html#jspecify-support)

Тест на паралельність затримує відповіді до моменту, коли всі три виклики стартували. Кожна підзадача перевіряє `Thread.currentThread().isVirtual()`, тому тест підтверджує факт паралельного старту без порівняння часу. Усі 12 тестів пройшли. Решта тестів перевіряє курси, значення за замовчуванням, порядок результатів, валідацію, помилки репозиторію, скасування з Java та закриття процесора.
