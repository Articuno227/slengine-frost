# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · [DE](README.de.md) · [PL](README.pl.md) · [ES](README.es.md) · [FR](README.fr.md) · [PT](README.pt.md) · **TR** · [JA](README.ja.md) · [ZH](README.zh.md)

Brawl Stars dereceli maç seçimleri için bağımsız Android çatalı (Android 8+).

## Özellikler

Kendinize ve takım arkadaşlarınıza ayrı öneriler, takım kompozisyonu tavsiyeleri, Frost ekran üstü katmanı ve Material You. Live, ekran yakalama ve diğer uygulamaların üzerinde gösterme izinleri gerektirir; oyun içindeki tüm kararlar manueldir.

## Ekran görüntüleri

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.4 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.4 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.4 — settings"></a>
</p>

*Demo verileriyle gerçek Slengine Frost 1.4 ekranları.*

## Durum

**1.4:** özel test adayı, nihai sürüm değil. Henüz herkese açık APK yok. Slesta, 30 Aralık 2026’da kendi koşullarına bağlı yazılı yayın izni verdi. Yayın için testlerin geçilmesi, sahibinin gerçek bir telefonda kurulum, güncelleme, ekran üstü katman ve tam bir seçim sürecini doğrulaması ve tam olarak bu APK’yı onaylaması gerekir. [CI ✓](https://github.com/Articuno227/slengine-frost/actions/runs/52762248714).

## Koşullar

Yalnızca mevcut GET API ve önbellek; ek periyodik sorgu, toplu veya arka plan isteği yok. 429’da dur, 503’te beş dakika bekle. Reklam, ödeme, ücretli özellik veya avantaj karşılığı bağış yok. Yeni takip veya ekran görüntüsü yükleme yok.

Aktif seçim süreçleri sunucuya GET istekleri kullanmaya devam eder. Aynı başarılı yanıtlar bellekte beş dakikaya kadar yeniden kullanılır (32 kayıt; kalıcı değil). Kaydedilen profil ve yerleşik veya önbelleğe alınan tanıma kaynakları cihazda saklanır. Maç sonrası otomatik sorguların ve arka planda veri yenilemenin yerini manuel yenileme alır; kesin lobi Elo’su şimdilik otomatik olarak alınamaz. Otomatik yenileme döngüsü yoktur.

## Katkıda bulunanlar ve destek

[Slesta’nın Slengine uygulamasının](https://github.com/Slesta21/slengine-ios) resmî olmayan çatalı. Slengine API: [slesdrafts.com](https://slesdrafts.com).

Slengine Frost **Articuno227** tarafından geliştirilir. [Frost hatalarını burada bildirin](https://github.com/Articuno227/slengine-frost/issues), Slengine’e değil.

[Lisans](../../LICENSE) · Yapay zekâ destekli geliştirme: Dottie (ChatGPT, OpenAI). Resmî olmayan hayran projesi; Supercell tarafından onaylanmamıştır.
