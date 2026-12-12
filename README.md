<div dir="rtl">

# JARVIS

> به یاد تونی 

Kotlin

[![Build](https://github.com/arefkyanmehr1/JARVIS/actions/workflows/ci.yml/badge.svg)](https://github.com/arefkyanmehr1/JARVIS/actions)
[![Release](https://img.shields.io/github/v/release/arefkyanmehr1/JARVIS?label=version&color=blue)](https://github.com/arefkyanmehr1/JARVIS/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Stars](https://img.shields.io/github/stars/arefkyanmehr1/JARVIS?style=social)](https://github.com/arefkyanmehr1/JARVIS/stargazers)

[English](README.en.md) · [فارسی](README.md)

<!-- تصویر معرفی پروژه در اینجا قرار گیرد: ![نمای کلی پروژه](docs/screenshot.png) -->

## فهرست مطالب

- [معرفی](#معرفی)
- [قابلیتهای کلیدی](#قابلیتهای-کلیدی)
- [پیشنیازها](#پیشنیازها)
- [شروع سریع](#شروع-سریع)
- [متغیرهای محیطی](#متغیرهای-محیطی)
- [ساختار پروژه](#ساختار-پروژه)
- [نقشه راه](#نقشه-راه)
- [مشارکت](#مشارکت)
- [سوالات متداول](#سوالات-متداول)
- [منابع](#منابع)

## معرفی

به یاد تونی . این پروژه با تمرکز بر سادگی، استقرار سریع و نگهداری آسان طراحی شده است و تمام اجزای مورد نیاز برای اجرا را در اختیار کاربر قرار میدهد.

## قابلیتهای کلیدی

- **Run Locally**

## پیشنیازها

- اندروید استودیو و JDK 21

## شروع سریع

<div dir="ltr">

```bash
./gradlew assembleDebug
```

</div>

## متغیرهای محیطی

| نام متغیر | توضیح |
| --- | --- |
| `GEMINI_API_KEY` | مقدار مربوطه را در محیط خود تنظیم کنید |

## ساختار پروژه

<div dir="ltr">

```
├── `README.md`
├── `app`
├── `build.gradle.kts`
├── `gradle`
├── `gradle.properties`
├── `metadata.json`
├── `settings.gradle.kts`
```

</div>

## دیاگرام معماری

<div dir="ltr">

```mermaid
flowchart LR
  A[ورودی کاربر] --> B[لایه رابط]
  B --> C[لایه منطق]
  C --> D[لایه داده]
  D --> E[خروجی]
```

</div>

## نقشه راه

- [x] مستندسازی استاندارد
- [x] انتشار نسخه پایدار
- [ ] بهبود عملکرد و تستهای خودکار
- [ ] افزودن نمونههای کاربردی بیشتر

## مشارکت

برای مشارکت، ابتدا یک Issue بسازید یا از میان Issueهای موجود یکی را انتخاب کنید. سپس تغییرات خود را در شاخهای جداگانه ارسال و با الگوی Pull Request تکمیل کنید.

## سوالات متداول

<details>
<summary>چگونه پروژه را اجرا کنم؟</summary>

مراحل بخش «شروع سریع» را دنبال کنید و در صورت نیاز فایل متغیرهای محیطی را از الگوی موجود بسازید.
</details>

<details>
<summary>آیا نیاز به اتصال اینترنت است؟</summary>

بسته به قابلیتهای مورد استفاده، برخی بخشها ممکن است نیاز به اتصال داشته باشند.
</details>

## منابع

- مستندات فناوریهای بهکاررفته
- کتابخانههای متنباز معرفیشده در فایلهای وابستگی
- سایر پروژهها: [aref-blubank](https://github.com/arefkyanmehr1/aref-blubank)، [JARVIS](https://github.com/arefkyanmehr1/JARVIS)، [notifaref-project](https://github.com/arefkyanmehr1/notifaref-project)

</div>
