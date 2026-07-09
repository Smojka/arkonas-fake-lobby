# Fake Lobby Auth

Velocity 3.5.x icin proxy-ici LimboAPI auth plugin'i.

## Ne yapar?

- Oyuncuyu gercek lobiye sokmadan LimboAPI sanal sunucusunda bekletir.
- Mevcut AuthMe MySQL/MariaDB tablosu ile `/login`, `/register`, `/logout` yapar.
- Korumali hesaplarda yeni IP girisini Discord buton onayina baglar.
- Onay gelmeden backend sunucuya gecisi engeller.

## Runtime gereksinimleri

- Java 21
- Velocity `3.5.0-SNAPSHOT`
- LimboAPI `1.1.27` plugin olarak Velocity `plugins/` klasorunde
- MySQL veya MariaDB AuthMe veritabani (`jdbc:mysql:` ve `jdbc:mariadb:` driver'lari jar'a gomulu)
- Discord bot token'i ve bildirim channel ID'si

## Build

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home ./gradlew clean test jar
```

Olusan jar:

```text
build/libs/fake-lobby-auth-0.1.0-all.jar
```

## Kurulum

1. Velocity `plugins/` klasorune LimboAPI jar'ini koy.
2. Bu plugin jar'ini Velocity `plugins/` klasorune koy.
3. Proxy'yi bir kez baslat; `plugins/fakelobbyauth/config.yml` olusur.
4. DB, hedef sunucu, Discord ve korumali oyuncu ayarlarini doldur.
5. Proxy'yi yeniden baslat.

Plugin, AuthMe disinda kendi tablolarini otomatik olusturur:

- `fake_lobby_approved_ips`
- `fake_lobby_pending_approvals`
- `fake_lobby_audit_log`
