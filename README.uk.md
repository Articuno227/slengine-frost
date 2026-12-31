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
**[1.9 — актуальний публічний реліз](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1 102 автоматичні тести пройдено (4 попередні пропуски); перевірка 1.9 на телефоні ще попереду.

**1.9:** Ручний бекап і відновлення, одноразове згортання після відліку (увімкнено за замовчуванням), необов’язкові локальні підказки результату з підтвердженням та попередні рекомендації за мапою в подіях, коли противники невідомі. Модифікатори подій не враховуються.

[Код версії 1.9](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## Попередній вигляд
Демонстраційні екрани з CI версії 1.9, не живі матчі.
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

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
