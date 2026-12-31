# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md) · Türkçe · [日本語](README.ja.md) · [한국어](README.ko.md)

Brawl Stars dereceli draftları için [Slengine](https://github.com/Slesta21/slengine-ios) uygulamasının bağımsız, resmî olmayan Android çatalı.

## Özellikler
- İlk aşamada üç brawler'lı takım planı ve her yuva için en fazla iki uyumlu alternatif; sen ve takım arkadaşların için ayrı öneriler.
- Kompakt iki sütunlu Frost katmanı, Material You, hareketli kart tanıma ve yeniden açılabilen izin kurulumu.
- Maç hazırlığında kazanma şansı ve üç müttefik için hedef, kaçınma ve destek önerileri; Frost varsayılan %90 boyut, düzeltilmiş %40 dokunma geçirgenliği saydamlığı ve isteğe bağlı tek seferlik küçültme.
- Kayıpsız dereceli veri sıkıştırması, optimize edilmiş tanıma ve daha hızlı CI.
- İsteğe bağlı elle girilen maç notları ve toplu performans ölçümleri: yalnızca cihazda, varsayılan olarak kapalı, açık onayla.

## Durum
**[1.9 — en güncel genel sürüm](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1.102 otomatik test başarılı (mevcut 4 atlama); 1.9'un gerçek telefonda doğrulanması henüz yapılmadı.

**1.9:** Elle yedekleme ve geri yükleme, başlangıç geri sayımı sonrası tek seferlik küçültme (varsayılan açık), onaylı isteğe bağlı yerel sonuç ipuçları ve rakipler bilinmiyorsa geçici harita önerileri. Etkinlik değiştiricileri modellenmez.

[1.9 kaynak kodu](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## Önizleme
1.9 sürümünün CI sürecinden sentetik demo ekranları; gerçek maçlar değil.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Kullanım ve gizlilik
Android 8+. Live için ekran yakalama ve üstte gösterme izni gerekir. Oyuncular kararları kendileri verir. Başarılı ve aynı draft GET istekleri beş dakikaya kadar yeniden kullanılır; profil ve tanıma önbellekleri cihazda kalır. Elle yenileme; ek sorgulama, ekran görüntüsü gönderme veya otomatik maç sonucu kaydı yok.

## Katkıda bulunanlar
[Slesta'nın Slengine](https://github.com/Slesta21/slengine-ios) uygulamasının resmî olmayan çatalı. Slengine API: [slesdrafts.com](https://slesdrafts.com).
Çatal sahibi: **Articuno227** · Yapay zekâ destekli geliştirme: **Dottie ve Astra (ChatGPT, by OpenAI)**.
[Lisans](LICENSE): Slesta'nın yazılı izniyle, kendi koşullarına bağlı olarak yayımlanabilir. Frost hatalarını Slengine'e değil [bu depoya](https://github.com/Articuno227/slengine-frost/issues) bildirin. Supercell tarafından onaylanmamış, resmî olmayan hayran projesi.

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
