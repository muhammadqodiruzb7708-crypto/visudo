# Vazifalar

Vazifa olish: `AGENTS.md`, 3-band. Yo'nalishlar fayllar kam to'qnashadigan qilib bo'lingan.

## A. Birlashtirish va tekshirish (avval shu)

- `merge-new-modules`: `claude/new-modules` ni `main` ga qo'shish (boat-boost; `boat-speed` alohida modul, qolsin).
- `merge-modules-2`: `yangi-modullar-2` ni qo'shish (A dagi birinchisidan keyin).
- `gametests`: yangi modullar uchun o'yin testlari (boat-clutch, water-walk, auto-ladder dan boshlang).
- `cleanup`: ishi `main` ga tushgan eski branchlar ro'yxatini egasiga berish (o'chirish egasining ruxsati bilan).

## B. Qurish

- `army-schematic` (band, `ai/army-schematic`): armiya ishchilari `.schem` / `.litematic` chizmani quradi.

## C. Ekran va yordamchilar

- `tps-meter`: server TPS ini ko'rsatish.
- `elytra-guard`: oldinda devor yoki lava bo'lsa ogohlantirish.

## D. Army va autopilot (`core`, `army`)

- `army-brain` (band, `ai/army-schematic`): tabiiy dunyoda yurish, ochlik, Nether, speedrun. Keyingi ishlar: g'orda bir nechta skelet bilan jang, blaze jangi, ajdaho bilan jangni tezlatish (hozir har qo'nishida 25 jon atrofida oladi), marvarid yig'ish, yer ostidagi portal va kichik qishloqlarni ham tanish, bo'sh sumkadan ajdahogacha bir yurishda, bir nechta botning birga speedrun qilishi.
- `physics-sim`: sakrash va yiqilishni oldindan hisoblash, unit testlar bilan.

## Qilinmaydi (Claude tavsiyasi)

Bot harakatini odamnikiga o'xshatib anti-cheat dan yashirish va haqiqiy o'yinchilarga qarshi avtomatik PvP zanjirlari.
