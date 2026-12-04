# Game Space – الهيكل (الروت اختياري)

```
app/src/main/java/com/example/gamespace/
├── GameSpaceApp.kt            تهيئة libsu (لا يُطلب الروت عند التشغيل)
├── MainActivity.kt            الشاشة الرئيسية
├── state/OverlayState.kt      حالة مشتركة (StateFlow) + حفظ الإعدادات
├── root/RootAccess.kt         حالة الروت: UNKNOWN / GRANTED / DENIED (يُطلب عند الحاجة فقط)
├── boost/GameBooster.kt       تنظيف الرام (روت أو بدونه)، معدل التحديث، كشف الألعاب
├── tweaks/Tweaks.kt           منسّق: الدقة (مع تراجع تلقائي)، MSAA، اللمس، معدل التحديث
├── tweaks/SystemTweaks.kt     أوامر الروت: CPU/GPU/Thermal، MSAA، لوحة اللمس
├── monitor/SystemMonitor.kt   بدون روت: بطارية/رام/حالة حرارية؛ مع الروت: FPS وحرارة CPU/GPU
├── overlay/OverlayService.kt  الزر العائم + اللوحة الجانبية + نقطة التصويب
└── ui/                        Theme, Components, OverlayUi, DisplayControls, CrosshairControls, GamePickerDialog
```

| الميزة | بدون روت | مع الروت |
|---|---|---|
| تنظيف الرام | killBackgroundProcesses | am force-stop + drop_caches |
| معدل التحديث | صلاحية تعديل الإعدادات | settings put system |
| CPU/GPU/Thermal | — | governor + kgsl (Qualcomm) |
| دقة العرض 4K/6K/8K | — | wm size / wm density مع تراجع تلقائي |
| MSAA | — | debug.egl.force_msaa (4x) |
| اللمس | سرعة المؤشر | + مهلة الضغط وعقد لوحة اللمس إن وُجدت |
| FPS | — | SurfaceFlinger --latency |

## ما لا يمكن تنفيذه خارج اللعبة
جودة جرافيك ببجي (Smooth→HDR) والإطارات داخل اللعبة؛ MSAA 12x غير موجود في أندرويد (الحد 4x).
