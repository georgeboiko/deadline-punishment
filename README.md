# Дедлайн и наказание

Личный планировщик с котиком и поросёнком. Когда отмечаешь последнее дело за день, они обнимаются.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/today-dark.webp">
  <img src="docs/screenshots/today.webp" alt="План на среду. В списке дел покупка струн, полив цветов и вечерняя репетиция">
</picture>

- **Календарь.** Выбирай неделю или месяц. Дела на весь день идут отдельной строкой, а у мероприятий видны начало и конец.
- **Списки и папки.** «Купить струны» можно добавить в список «Покупки» и одновременно в папку «Хобби». В обоих местах это одно и то же дело.
- **Все дела.** Фильтры по статусу и типу можно сочетать. Например, выбери «Активные» и «Мероприятия».

## На телефоне

<p align="center">
  <img src="docs/screenshots/phone-month.webp" width="32%" alt="Календарь на месяц с делами выбранного дня">
  <img src="docs/screenshots/phone-event.webp" width="32%" alt="Создание урока гитары с выбором времени и папки">
  <img src="docs/screenshots/phone-happy.webp" width="32%" alt="Тёмная тема. Все дела выполнены, котик и поросёнок обнимаются">
</p>

<details>
<summary>Расписание недели на компьютере</summary>

![Дела на весь день и расписание по часам в тёмной теме](docs/screenshots/week.webp)

</details>

<details>
<summary>Папка «Хобби» на планшете</summary>

<img src="docs/screenshots/tablet.webp" width="480" alt="Дела и мероприятия из папки «Хобби» на планшете">

</details>

## Попробовать локально

Для демо нужны Node.js 22.13+ и npm. Запусти клиент из корня репозитория.

```sh
cd frontend
npm ci
npm run dev
```

Открой [демо](http://localhost:5173/#demo). Оно работает без регистрации и бэкенда. При перезагрузке страницы вернутся исходные примеры.

Клиент написан на TypeScript и React, сервер — на Scala 3 с ZIO HTTP и PostgreSQL.

[Запуск и сборка](frontend/README.md) · [API](backend/openapi.yaml) · [Возможности первой версии](FUNCTIONAL_REQUIREMENTS.md) · [Планы](BACKLOG.md)
