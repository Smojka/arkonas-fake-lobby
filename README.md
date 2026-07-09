# Arkonas Fake Lobby

Arkonas Fake Lobby, Velocity proxy uzerinde gercek bir auth/lobi backend sunucusuna sokmadan oyuncuyu sanal bir limbo ortaminda bekleten AuthMe uyumlu login/register plugin'idir. Mevcut AuthMe MySQL/MariaDB veritabaniyla calisir, korumali hesaplarda yeni IP girisini Discord buton onayina baglar ve onay gelmeden oyuncunun hicbir backend sunucuya gecmesine izin vermez.

Bu proje LimboAuth kopyasi degildir. LimboAuth plugin'i kullanilmaz, kodu projeye tasinmamistir. Sadece Velocity uzerinde sanal server/dunya olusturmak icin LimboAPI runtime dependency olarak kullanilir.

## Ozellikler

- Velocity 3.5.x hedefli proxy-side auth akisi.
- LimboAPI ile proxy icinde sanal fake lobby.
- Mevcut AuthMe tablosundan `/login`.
- AuthMe uyumlu yeni kayit icin `/register`.
- Proxy-side `/logout`.
- Korumali oyuncu listesi.
- Korumali oyuncu yeni IP ile girerse Discord `Onayla` / `Reddet` butonlari.
- Yetkisiz Discord kullanicilarinin butonlara basmasi engellenir.
- Discord kapaliysa, mesaj atilamazsa, onay timeout olursa veya reddedilirse fail-closed davranis.
- Auth tamamlanmadan ve IP onayi bitmeden backend sunucuya gecis engeli.
- AuthMe disinda plugin'e ait audit ve approval tablolari.
- Fat jar: JDBC driver, JDA, HikariCP, SnakeYAML ve crypto dependency'leri jar'a gomuludur.

## Mimari

```text
Minecraft Client
      |
      v
Velocity Proxy
      |
      +-- Arkonas Fake Lobby
      |     |
      |     +-- LimboAPI sanal lobby
      |     +-- AuthMe DB login/register
      |     +-- Discord IP approval
      |     +-- Backend connect gate
      |
      v
Gercek backend sunucu
```

Oyuncu ilk baglandiginda LimboAPI tarafindan uretilen sanal dunyada tutulur. `/login` veya `/register` basarili olmadan backend sunuculara gecemez. Korumali hesaplarda auth basarili olsa bile yeni IP Discord tarafindan onaylanmadan backend aktarimi yapilmaz.

## Gereksinimler

- Java 21
- Velocity `3.5.0-SNAPSHOT`
- LimboAPI `1.1.27` Velocity plugin'i
- MySQL veya MariaDB uzerinde AuthMe veritabani
- Discord bot token'i
- Discord bildirim kanali ID'si
- Korumali hesaplari onaylayacak Discord user ID veya role ID listesi

## Kurulum

1. Velocity proxy'yi Java 21 ile calistir.
2. LimboAPI jar'ini Velocity `plugins/` klasorune koy.
3. Release sayfasindan `arkonas-fake-lobby-0.1.0-all.jar` dosyasini indir.
4. Jar'i Velocity `plugins/` klasorune koy.
5. Proxy'yi bir kez baslat.
6. `plugins/fakelobbyauth/config.yml` dosyasi olusur.
7. DB, AuthMe kolonlari, hedef server, Discord ve korumali oyuncu ayarlarini doldur.
8. Proxy'yi yeniden baslat.

## Config

Ilk calistirmada plugin su dosyayi olusturur:

```text
plugins/fakelobbyauth/config.yml
```

Ornek config kaynakta bulunur:

```text
src/main/resources/config.example.yml
```

Temel alanlar:

```yaml
database:
  jdbcUrl: "jdbc:mysql://127.0.0.1:3306/authme?useSSL=false&characterEncoding=utf8"
  username: "authme"
  password: "change-me"
  poolSize: 5

authme:
  table: "authme"
  usernameColumn: "username"
  realNameColumn: "realname"
  passwordColumn: "password"
  saltColumn: ""
  ipColumn: "ip"
  lastLoginColumn: "lastlogin"
  loggedColumn: "isLogged"
  passwordHash: "SHA256"
  pbkdf2Rounds: 10000

limbo:
  targetServer: "lobby"

discord:
  enabled: true
  botToken: "DISCORD_BOT_TOKEN"
  channelId: "123456789012345678"
  allowedUserIds:
    - "123456789012345678"
  allowedRoleIds:
    - "123456789012345678"
  approvalTimeoutSeconds: 300

security:
  protectedPlayers:
    - "admin"
  minPasswordLength: 6
  disconnectOnLogout: false
```

## AuthMe DB uyumlulugu

V1 hedefi MySQL/MariaDB'dir. `jdbc:mysql:` ve `jdbc:mariadb:` driver'lari jar'a gomuludur.

Plugin mevcut AuthMe tablosunu kullanir. Tablo ve kolon adlari config'ten gelir. Boylece standart AuthMe kurulumlari ve kolon adlari farkli eski kurulumlar ayni plugin ile calistirilabilir.

Yeni kayitlarda plugin:

- `usernameColumn` alanina lowercase username yazar.
- `realNameColumn` alanina oyuncunun gorunen adini yazar.
- `passwordColumn` alanina AuthMe uyumlu hash yazar.
- `saltColumn` doluysa ayri salt kullanan algoritmalar icin salt yazar.
- `ipColumn`, `lastLoginColumn`, `loggedColumn` alanlarini gunceller.

Desteklenen `passwordHash` degerleri:

- `BCRYPT`
- `BCRYPT2Y`
- `ARGON2`
- `ARGON2ID`
- `PBKDF2`
- `PBKDF2BASE64`
- `SHA256`
- `SALTEDSHA256`
- `SALTEDSHA512`

Config'te desteklenmeyen bir hash secilirse plugin fail-fast kapanir. Bu bilerek yapilir; hatali hash ile kullanici kaydi bozmak yerine sunucuyu guvenli sekilde durdurur.

## Plugin tablolari

AuthMe tablosuna ek olarak su tablolar otomatik olusturulur:

```text
fake_lobby_approved_ips
fake_lobby_pending_approvals
fake_lobby_audit_log
```

Bu tablolar sadece IP onay sistemi icindir. AuthMe kullanici tablosunun yerine gecmez.

## Giris akisi

Kayitli oyuncu:

```text
Oyuncu baglanir
  -> Limbo fake lobby
  -> /login <sifre>
  -> AuthMe DB dogrulama
  -> korumali degilse backend
  -> korumaliysa IP onay kontrolu
  -> yeni IP ise Discord onayi
  -> onaylanirsa backend
```

Kayitsiz oyuncu:

```text
Oyuncu baglanir
  -> Limbo fake lobby
  -> /register <sifre> <sifre>
  -> AuthMe uyumlu hash olusturma
  -> AuthMe DB insert
  -> backend aktarimi
```

Korumali hesap yeni IP:

```text
/login basarili
  -> IP onayli degil
  -> Discord mesaji gonderilir
  -> oyuncu limbo'da bekler
  -> Onayla: IP kaydedilir, backend'e aktarilir
  -> Reddet: oyuncu disconnect
  -> Timeout: oyuncu disconnect
  -> Discord hatasi: oyuncu disconnect
```

## Komutlar

Oyuncu komutlari:

```text
/login <sifre>
/l <sifre>
/register <sifre> <sifre>
/reg <sifre> <sifre>
/logout
```

Admin durum komutu:

```text
/fakelobbyauth
/flauth
```

Admin komutu icin permission:

```text
fakelobbyauth.admin
```

## Discord kurulumu

1. Discord Developer Portal'da bot olustur.
2. Bot token'ini config'e yaz.
3. Botu sunucuya ekle.
4. Bildirim kanalinin ID'sini `channelId` alanina yaz.
5. Onay verecek kullanicilari `allowedUserIds` alanina veya rolleri `allowedRoleIds` alanina ekle.
6. `discord.enabled: true` yap.

Bot mesajinda iki buton bulunur:

- `Onayla`: IP'yi korumali hesap icin onaylar.
- `Reddet`: giris denemesini reddeder ve oyuncuyu dusurur.

Yetkisiz biri butona basarsa islem yapilmaz ve ephemeral hata cevabi alir.

## Guvenlik modeli

Bu plugin fail-closed olacak sekilde yazilmistir.

- Auth sistemi hazir degilse backend baglantisi reddedilir.
- DB okunamazsa login/register tamamlanmaz.
- Discord bildirimi gonderilemezse korumali hesap backend'e alinmaz.
- Discord onayi timeout olursa IP onaylanmaz.
- Onay suresi bittikten sonra basilan buton kabul edilmez.
- Backend aktarimi sadece proxy-side session `AUTHENTICATED` oldugunda denenir.
- Korumali hesaplarda auth basarili olsa bile yeni IP icin onay zorunludur.

## LimboAPI ve LimboAuth farki

Bu proje LimboAuth kullanmaz.

LimboAPI, Velocity uzerinde sanal server/dunya olusturmak icin gerekli dusuk seviye altyapidir. Velocity tek basina oyuncuyu gercek bir backend'e sokmadan play state'te tutamaz. Bu nedenle fake lobby icin LimboAPI gerekir.

LimboAuth ise LimboAPI ustune yazilmis ayri bir auth plugin'idir. Bu proje LimboAuth kodunu kopyalamaz, LimboAuth jar'ini gerektirmez ve auth mantigini kendi icinde uygular.

Runtime'da gerekenler:

```text
plugins/LimboAPI.jar
plugins/arkonas-fake-lobby-0.1.0-all.jar
```

Gerekmeyen:

```text
plugins/LimboAuth.jar
```

## Build

Java 21 ile:

```bash
./gradlew clean test jar
```

Bu makinede Homebrew OpenJDK 21 ile:

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home ./gradlew clean test jar
```

Olusan jar:

```text
build/libs/arkonas-fake-lobby-0.1.0-all.jar
```

## Testler

Test suite sunlari kapsar:

- AuthMe `PBKDF2` fixture dogrulama
- AuthMe `PBKDF2BASE64` fixture dogrulama
- `SHA256`, `SALTEDSHA256`, `SALTEDSHA512` hash round-trip
- `BCRYPT` ve `BCRYPT2Y` hash round-trip
- H2 MySQL mode ile AuthMe tablo insert/find/update
- Login/logout DB kolon guncellemeleri
- IP approval pending/approve lifecycle

Calistirma:

```bash
./gradlew test
```

## Release

Release jar'i GitHub Releases uzerinden yayinlanir. Jar fat jar olarak paketlenir; Velocity API ve LimboAPI compile-only kalir, cunku bunlar proxy runtime'inda bulunmalidir.

Release asset:

```text
arkonas-fake-lobby-0.1.0-all.jar
```

## Bilinen sinirlar

- V1 sadece MySQL/MariaDB AuthMe DB hedefler.
- SQLite AuthMe DB icin once MySQL/MariaDB'ye tasima gerekir.
- Velocity `3.5.0-SNAPSHOT` hedeflenmistir.
- LimboAPI runtime uyumlulugu canli Velocity ortaminda smoke edilmelidir.
- Bu repo unit/integration testlerden gecmistir; gercek Velocity + Discord + MariaDB ortaminda final smoke ayrica yapilmalidir.
