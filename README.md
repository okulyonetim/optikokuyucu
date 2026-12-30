# Optik Okuyucu

Android üzerinde tamamen bağımsız çalışan, yüksek hızlı ve yüksek doğruluklu kamera tabanlı OMR / Optik Okuyucu uygulaması.

## Durum

Uygulama sınav oluşturma, sihirbazla veya elle form tasarlama, kamera/galeri ile okuma, puanlama, yayınevi formunu fotoğraftan tanıtma, cevap anahtarını PDF veya resimden alma, raporlama (Excel, PDF), kontrol listesi, soru analizi, kazanım raporu, öğrenci gelişim grafiği, telefon yedeği ve Okul Yönetim ile eşitleme özelliklerini içerir. Temel ilke değişmedi: önce güvenilir ve düşük gecikmeli OMR motoru.

## Teknoloji tabanı

- Android / Kotlin
- Jetpack Compose
- CameraX
- AGP 9.4.0 / Gradle 9.6.0
- compileSdk 37 / targetSdk 36 (güncel kütüphaneler API 37 ile derlenir; çalışma zamanı davranışı kararlı Android 16 tabanında kalır)
- OpenCV 5.0.0 (OMR çekirdeği Kotlin + OpenCV ile çalışır; native NDK katmanı henüz yok)

Android 17 / API 37, kararlı SDK tabanına geçtiğinde ayrıca değerlendirilecektir.

## Geliştirme modeli

Bilgisayar zorunlu değildir. Kod GitHub üzerinden yönetilir ve her `main` güncellemesinde GitHub Actions imzalı release APK üretir.

APK, başarılı workflow çalışmasının `optik-okuyucu-apk` artifact'ından alınabilir.

Başarılı her `main` derlemesinden sonra APK, GitHub Releases altında `optik-okuyucu.apk` adıyla yayımlanır. En güncel sürümün sabit indirme adresi:
`https://github.com/okulyonetim/optikokuyucu/releases/latest/download/optik-okuyucu.apk`

## Mimari

Ayrıntılar için [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) dosyasına bakın.
