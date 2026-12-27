<div align="center">

# مرصد السماء · Marsad

**Marsad: Sky Observatory**

خريطة سماء عربية تتحكم بتلسكوب Celestron من جوالك
<br>
An Arabic-first sky map that drives your Celestron telescope over WiFi

[![Release](https://img.shields.io/github/v/release/ysgamdi-lgtm/marsad?label=download)](https://github.com/ysgamdi-lgtm/marsad/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/license-GPLv3-blue)](stardroid-v2/LICENSE.md)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3ddc84)

<img src="docs/images/map.png" width="24%" alt="خريطة السماء بالعربية"> <img src="docs/images/control.png" width="24%" alt="لوحة التحكم بالتلسكوب"> <img src="docs/images/battery.png" width="24%" alt="نسبة بطارية التلسكوب">

[العربية](#العربية) · [English](#english)

</div>

## العربية

تطبيق أندرويد مجاني ومفتوح المصدر، بلا إعلانات ولا اشتراك ولا حسابات.

### الميزات

- **خريطة سماء بالعربية** تتبع حركة جوالك، مع النجوم والكواكب والمجموعات النجمية وأجرام السماء العميقة.
- **الاتصال بالتلسكوب** عبر شبكته مباشرة، دون إنترنت.
- **محاذاة بنجمين أو ثلاثة**، حتى لو لم يكن التلسكوب مستويًا تمامًا أو موجّهًا للشمال.
- **توجيه تلقائي وتتبّع:** اضغط على أي جرم في الخريطة، ثم «وجّه التلسكوب إلى هنا».
- **لوحة تحكم فوق الخريطة** بأسهم وسرعات وقائمة أهداف جاهزة.
- **نسبة بطارية التلسكوب:** تعرف هل تكمل الرصد أو توصله بالكهرباء، وتعرف إذا كان يشحن. النسبة تقديرية من جهد البطارية.
- **أوقات الشروق والغروب** وما يستحق الرصد الليلة.

### التثبيت

1. حمّل ملف APK من صفحة [الإصدارات](https://github.com/ysgamdi-lgtm/marsad/releases/latest).
2. افتحه على جوالك أو تابلتك (أندرويد 9 أو أحدث)، واسمح بالتثبيت من هذا المصدر.

### الاستخدام مع التلسكوب

1. شغّل التلسكوب، واتصل من إعدادات الواي فاي بشبكته (يبدأ اسمها بـ `CELESTRON`).
2. افتح التطبيق واضغط «اتصال».
3. أضف نجمًا للمحاذاة، ووسّطه في العدسة بالأسهم، ثم اضغط «تم التوسيط». كرّرها مع نجم في جهة ثانية من السماء.
4. اضغط على أي جرم، ثم «وجّه التلسكوب إلى هنا».

> ⚠️ لا توجّه التلسكوب إلى الشمس أو قربها أبدًا دون فلتر شمسي معتمد على فتحته الأمامية.

### التلسكوبات

البطارية مجرّبة على تلسكوب Celestron حقيقي. صُمم الاتصال لتلسكوبات Celestron ذات الواي فاي المدمج مثل NexStar Evolution،
ولوحدة SkyPortal WiFi. إذا جرّبته على طراز آخر فأخبرنا بالنتيجة في [البلاغات](https://github.com/ysgamdi-lgtm/marsad/issues).

---

## English

A free, open-source Android app with no ads, subscriptions or accounts.

### Features

- **A sky map in Arabic** that follows your phone, with stars, planets, constellations and deep-sky objects. English and other languages are included.
- **Direct telescope connection** over the mount's own WiFi. No internet needed.
- **Two or three star alignment** that works even if the mount is not level or pointed north.
- **GoTo and tracking:** tap any object, then send the telescope to it.
- **On-map control panel** with direction arrows, speeds and a ready list of targets.
- **Telescope battery level** and charging state, estimated from the battery's voltage.
- **Rise and set times**, and what is worth seeing tonight.

### Install

Download the APK from [Releases](https://github.com/ysgamdi-lgtm/marsad/releases/latest) and open it on a phone or tablet with Android 9 or later.

### Telescopes

The battery reading has been confirmed on a real Celestron telescope. The connection is designed for Celestron mounts with built-in WiFi, such as the
NexStar Evolution, and for the SkyPortal WiFi module. Tried another model? Please
[tell us](https://github.com/ysgamdi-lgtm/marsad/issues) how it went.

> ⚠️ Never point a telescope at or near the Sun without a certified solar filter over its front.

### Build

With JDK 17 and the Android SDK, from `stardroid-v2`:

```
./gradlew :app:assembleFdroidDebug
```

---

## Credits and licence · الحقوق والترخيص

Marsad is developed by **YSGAMDI@**. It is a modified version of [Sky Map](https://github.com/sky-map-team/stardroid)
by Penterakt LLC and its contributors, whose sky map it is built on. The telescope control, the
battery reading, the Arabic edition and the artwork were added in Marsad.

مرصد السماء من تطوير **YSGAMDI@‎**، وهو نسخة معدّلة من مشروع [Sky Map](https://github.com/sky-map-team/stardroid)
المفتوح المصدر لشركة Penterakt LLC والمساهمين فيه، ومنه خريطة السماء. أُضيف في مرصد: التحكم بالتلسكوب، ونسبة
البطارية، والنسخة العربية، والأيقونات.

Licensed under [GPLv3](stardroid-v2/LICENSE.md); see [NOTICE](stardroid-v2/NOTICE.md). Celestron's AUX protocol was implemented from
public documentation, with no SkyPortal code. Marsad is independent, and is not affiliated with Sky Map, Penterakt LLC or Celestron.

[Terms](TERMS.md) · [Privacy](PRIVACY_POLICY.md)
