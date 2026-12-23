# AI lar uchun yo'riqnoma (ish boshlashdan OLDIN to'liq o'qing)

## Egasi nimani xohlaydi

- visudo: Minecraft 1.21.11 (Fabric, Java 21) modi. Faqat yakka o'yin va ruxsat berilgan serverlar uchun.
- Foydali modullar va yordamchilar: harakat, qurish, omon qolish, ekran ma'lumotlari, autopilot va army botlari.
- Sifat sondan muhim. `TODO` va yarim kod qoldirilmaydi.

## Ish tartibi

1. `AGENTS.md`, `TASKS.md` va `AI-HANDOFF.md` ni o'qing.
2. `git fetch --all` qiling. Ochiq pull requestlar va branchlarni ko'ring, boshqa AI qilayotgan ishni takrorlamang.
3. `TASKS.md` dan bitta vazifa oling. Kod yozishdan oldin `ai/<vazifa>` branchida **draft pull request** oching. Bu vazifa band degani. Shu nomli PR bor bo'lsa, boshqa vazifa oling.
4. Bir PR = bitta vazifa. Kichik bo'lsin.
5. Modul qo'shishdan oldin nomi `main` va ochiq branchlarda yo'qligini tekshiring.
6. `ModuleList.java` da faqat oxiriga qator qo'shing. Konfliktda ikkala tomonning qatorlari qoladi.
7. Tugagach build va o'yin testi natijasini tekshiring. CI yashil bo'lishi o'yin testi o'tganini bildirmaydi: `ci` branchidagi `status.txt` ni o'qing.
8. `AI-HANDOFF.md` log boshiga yozing: nima qilindi, nima tekshirilmadi.
9. `main` ga o'zingiz merge qilmang va force push qilmang. Egasi tasdiqlaydi.
