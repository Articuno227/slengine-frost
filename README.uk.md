# Slengine Frost ❄️

[English](README.md) · Українська · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md) · [Türkçe](README.tr.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

Незалежний неофіційний Android-форк [Slengine](https://github.com/Slesta21/slengine-ios) для рейтингових драфтів Brawl Stars.

## Можливості
- Завчасний план із трьох бравлерів і до двох сумісних замін на слот; окремі поради для себе та союзників.
- Компактний двоколонковий оверлей Frost, Material You, розпізнавання рухомих карток і доступне повторне налаштування дозволів.
- Фінальна підготовка: шанс перемоги й підказки для всіх трьох союзників (ціль, кого уникати, кому допомогти); розмір Frost 90%, виправлена прозорість Tap Through 40% та одноразове згортання за бажанням.
- Безвтратне стиснення рейтингових даних, оптимізоване розпізнавання та швидший CI.
- Необов’язкові ручні нотатки матчів та агреговані заміри швидкодії: тільки локально, вимкнені за замовчуванням, за явною згодою.

## Статус
**[1.8 — актуальний публічний реліз](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1 052 автоматичних тестів пройдено (4 попередні пропуски); власник перевірив встановлення/оновлення, оверлей і повний драфт на телефоні.

**1.9 готується:** ручний бекап і відновлення, одноразове згортання після зникнення відліку початку матчу, увімкнене за замовчуванням, необов’язкові локальні підказки результатів із підтвердженням для персональних рекомендацій. Якщо противники ще невідомі під час події, локальні дані мапи й відомих союзників дають попередні поради без вигаданих противників та врахування модифікаторів події.

[Код версії 1.8](https://github.com/Articuno227/slengine-frost/tree/c5ac40d4ef4d85ea49e8b5ff222172f05a366212)

## Попередній вигляд
Демонстраційні екрани з CI версії 1.8, не живі матчі.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Використання та приватність
Android 8+. Для Live потрібні захоплення екрана й оверлей. Гравці приймають рішення вручну. Ідентичні успішні GET-запити драфту кешуються до п’яти хвилин; кеш профілю й розпізнавання локальний. Ручне оновлення; без зайвого опитування сервера, надсилання скриншотів чи автоматичного запису результатів матчів.

## Авторство
Неофіційний форк [Slengine від Slesta](https://github.com/Slesta21/slengine-ios). Slengine API: [slesdrafts.com](https://slesdrafts.com).
Власник форку: **Articuno227** · AI-розробка: **Dottie та Astra (ChatGPT, by OpenAI)**.
[Ліцензія](LICENSE): Slesta письмово дозволив публікацію за його умовами. Повідомляйте про помилки Frost у [нашому репозиторії](https://github.com/Articuno227/slengine-frost/issues), а не Slengine. Неофіційний фан-проєкт, не схвалений Supercell.

[Development](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/android-app/benchmarks/recognition/README.md)
