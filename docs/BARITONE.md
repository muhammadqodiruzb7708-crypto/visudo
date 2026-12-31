# Autopilot: Baritone darajasiga chiqarish rejasi

Baritone kodi ko'chirilmaydi: funksiyalar o'zimizda qaytadan yoziladi. Har bosqich build va o'yin sinovidan o'tgach keyingisiga o'tiladi.

## Hozirgi holat
- Bor: koordinataga yurish, navbat, patrul, ergashish, saqlangan joylar.
- Yozilgan, lekin hali build qilinmagan: tanlangan blokni qazish (`AutoMine`).
- Alohida modul sifatida bor, autopilotga ulanmagan: dehqonchilik, sxema qurish, elytra uchish.

## Bosqichlar
1. Build va sinov: hozirgi qazishni ishlatib, xatolarini tuzatish.
2. Blok qo'yish: ko'prik, ustun (pillar), tik pastga xavfsiz tushish.
3. Suv chelagi bilan yiqilishdan saqlanish, parkur.
4. Uzoq masofa: chank keshi, qisman yo'llarni ulash, `explore`, `surface`.
5. Hudud ishlari: tanlash, tozalash, to'ldirish, tunnel.
6. Dehqonchilik, qurish va elytrani autopilotga ulash.
7. Buyruqlar: `thisway`, `come`, `find`, `invert`, `axis`, qora ro'yxat.

## Takrorlanmasligi kerak bo'lgan xatolar (har biriga test)
- Bir joyda aylanib qolish: urinishlar soni cheklanadi, sababi aytiladi.
- Lavaga yoki suv oqimiga yo'l ochish: qazishdan oldin qo'shni bloklar tekshiriladi.
- O'yinchi qurgan narsalarni buzish: himoyalangan hududlar va bloklar ro'yxati.
- Asbob sinib ketishi: zaxira chegarasi.
- Sumka to'lganda behuda qazish: to'xtaydi yoki sandiqqa bo'shatadi.
- Moblar, ochlik va nafas yetishmasligini e'tiborsiz qoldirish: ishni to'xtatib, xavfni hal qiladi.
