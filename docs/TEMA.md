# Arayüz tasarımı

Görünüm uygulama simgesinden gelir: çam yeşili, hardal ve mercan. Açık tema optik kağıdın soğuk beyazı, koyu tema
kara tahtanın siyahıdır. Büyük yüzeyler renkle boyanmaz; renk yalnız küçük öğelerde görünür ve her renk tek iş görür.

| Renk | Kullanıldığı yer |
| --- | --- |
| Çam (`primary`) | Etkileşim: asıl düğme, seçili seçenek, seçili sekme, simgeler |
| Hardal (`OptikTheme.colors.highlight`) | Yalnız "Kağıt oku" düğmesi ve sekmelerdeki bekleyen iş sayısı. Üzerinde her zaman koyu yazı olur |
| Yeşil / mercan / kehribar (`OptikTheme.result`, `OptikTheme.status`) | Doğru / yanlış / kontrol gerekiyor |

Ayırt edici öğe **baloncuk şerididir** (`BubbleStrip`): sınavda her baloncuk bir öğrenci, öğrenci kağıdında bir sorudur.

## Dosyalar

`app/src/main/java/com/okulyonetim/optikokuyucu/ui/theme/`

| Konu | Dosya | Kullanım |
| --- | --- | --- |
| Renkler | `OptikColors.kt` | `MaterialTheme.colorScheme.*`, `OptikTheme.status.success.content`, `OptikTheme.result.correct`, `OptikOverlay.locked` |
| Yazı tipi (Mona Sans) ve boyutlar | `OptikTypography.kt` | `MaterialTheme.typography.titleSmall`, sayılarda `numeralStyle(OptikTextSize.heading)` |
| Köşeler | `OptikShapes.kt` | `OptikShape.md`, liste satırında `OptikShape.segment(index, count)` |
| Boşluk ve çizgi | `OptikSpacing.kt` | `OptikSpacing.page`, `OptikBorder.hairline` |
| Tema girişi, sistem çubukları | `OptikTheme.kt` | `OptikTheme(darkTheme) { … }` (uygulamada `OptikProductTheme` çağırır) |

Ortak bileşenler `ui/` altındadır. Yeni ekranda önce bunlara bakın:

| İhtiyaç | Bileşen |
| --- | --- |
| Sayfa başlığı, sekmeler, alt gezinme, alttan açılan işlem listesi | `ProductBars.kt`: `ProductTopBar`, `ProductTabs`, `ProductActionSheet` |
| Kart, liste satırı, bölüm, rozet, bilgi şeridi, boş durum | `ProductUi.kt`: `ProductPanel`, `ProductListRow`, `ProductSettingsSection`, `ProductNotice`, `ProductEmptyState` |
| Düğme, seçenek, yazı ve seçim alanı | `ProductControls.kt`: `ProductPrimaryButton`, `ProductFilterPill`, `ProductSegmentedChoice`, `ProductTextField` |
| Baloncuk şeridi, dokunulan şık | `BubbleStrip.kt`: `BubbleStrip`, `AnswerBubble` |
| Form editörünün alan sayfaları | `DesignerAreaForm.kt`: `AreaEditorScaffold`, `AreaStepper` |

## Kurallar

- Ekranlarda ham renk (`Color(0xFF…)`), sabit yazı boyutu veya sabit köşe yazmayın.
- Yüzeyler çizgiyle veya gölgeyle değil tonla ayrılır. Çizgi yalnız yazı alanlarında ve seçili kartta vardır.
- Uzun listeler kopuk kartlar yerine tek yaprak gibi durur: `OptikShape.segment` ve `OptikSpacing.segment`.
- Bir sayfada tek asıl düğme olur; diğer işler `ProductSecondaryButton` veya menüdedir.
- Anlam yalnız renkle verilmez; rozet ve baloncukta biçim de değişir.
- Simge olarak yazı işareti (✓, ⋮, ›) kullanmayın; `Icons.Rounded` kullanın ve `contentDescription` verin.
- Yazılar kısa ve düz cümledir, her sözcüğü büyük harfle başlatmayın.

## Renk değiştirirken

1. `OptikColors.kt` içindeki değeri değiştirin.
2. `./gradlew :app:testDebugUnitTest --tests '*OptikThemeContrastTest'` çalıştırın. Test, açık ve koyu temadaki
   her metin/zemin çiftinin WCAG AA (4.5:1) ve çizgilerin 3:1 kontrastını doğrular; ihlalde hangi çiftin
   bozulduğunu söyler. GitHub'daki CI de aynı testi her push'ta çalıştırır.
3. Kâğıt/kamera üzerine çizilen renkler (`OptikOverlay`) fotoğraf veya beyaz kâğıt üzerinde olduğundan temadan
   bağımsızdır.

## Yazı tipi

Arayüz, Mona Sans'tan (SIL OFL; lisans metni `res/raw/mona_sans_ofl.txt`) üretilen `res/font/optik_sans_*.ttf` dosyalarını
kullanır: `text` normal genişlik, `display` %112 genişlik. **Her ağırlık ayrı dosyadır; değişken yazı tipi kullanmayın.**
Android 16'da istenen ağırlık uygulanmıyor ve bütün yazılar en ince ağırlıkta görünüyordu; önizlemeler bunu göstermez.
`OptikFontFilesTest` bunu denetler. Bitişik harfler Türkçede i/ı ayrımını bozduğu için kapalıdır. Basılan formlar Noto Sans
kullanır (`DesignerTypography`); form editöründeki kâğıt çizimleri bu yazı boyutu merdiveninin dışındadır.
