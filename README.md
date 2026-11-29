# Station Control

App Android **non ufficiale** per gestire la Vodafone Power Station Wi-Fi 6 (SHG3060) sulla
rete di casa. Usa la UI web locale del modem (`http://vodafone.station`), senza cloud Vodafone
e senza l'API con certificato dell'app ufficiale.

> **Non affiliata a Vodafone.** "Vodafone" e "Power Station" sono marchi dei rispettivi
> titolari, citati solo per descrivere la compatibilità. Il progetto non include logo, asset,
> stringhe o codice dell'app ufficiale.

## Funzioni

- **Home**: stato connessione, dispositivi online/totali/offline
- **Dispositivi**: rinomina locale, tipo con icona, copia di IP/MAC/IPv6, blocco MAC
  (lista gestita dall'app), unione delle voci doppie per banda
- **Wi-Fi**: SSID e password 2.4/5 GHz, rete ospiti, band steering con esclusioni,
  programmazione oraria, WPS (on/off e Pair), canale/banda 2.4/5 GHz, pull-to-refresh
- **Rete**: IP pubblico, gateway, DNS (automatico/manuale IPv4+IPv6), rete locale, porte LAN
  con velocità, canali Wi-Fi, firmware, uptime, CPU, memoria, data/ora, seriale; DynDNS,
  Wake-on-LAN, DMZ, protezione DoS, server DHCP (principale/ospiti), risparmio energetico
  LED, log eventi
- **Sicurezza**: firewall, ping, UPnP, port forwarding; controllo accessi e port triggering
  (implementati, ma il firmware attuale non li persiste)
- **Manutenzione**: riavvio della Station, log eventi
- **WebView integrata** per le pagine non ancora native, con login automatico e menu
- **Extra**: tema sistema/chiaro/scuro, aggiornamenti in app, backup delle impostazioni locali,
  profili casa/fuori casa con VPN
- **Una Station alla volta**: per gestire una seconda Station cambiare l'host nelle Impostazioni

## Limiti noti

- **Controllo accessi e port triggering**: sul firmware `XS6_4.4.01.03` le API restituiscono
  liste vuote e le scritture non persistono; l'app lo segnala.
- **DNS manuale e canale/banda Wi-Fi**: il firmware può ignorare la modifica; l'app rilegge
  e segnala l'errore invece di mostrare un falso successo.
- **LED**: `led_status` è il risparmio energetico LED: spegne i LED fissi, restano accesi
  Power e i LED lampeggianti (es. Internet rosso). Non c'è un controllo per il solo LED
  Internet lampeggiante.
- **Potenza Wi-Fi**: non è esposta dal firmware; l'app permette di cambiare canale e banda.
- **Notifiche**: non incluse in questa versione.
- **Biometrico**: attivo nella release, spento nella build debug usata per i test.

## Requisiti

- Android 8.0 o successivo (minSdk 26)
- Firmware SHG3060 (serie `XS6_*`)
- Telefono o tablet sulla stessa rete della Station

## Build

```sh
./gradlew :app:assembleDebug
```

Per una release firmata:

1. crea una chiave una volta sola:

```sh
keytool -genkeypair -v -keystore station-control.jks -alias station-control \
  -keyalg RSA -keysize 4096 -validity 10000
```

2. copia `keystore.properties.example` in `keystore.properties` e compila i valori;
3. esegui:

```sh
./gradlew :app:assembleRelease
```

`keystore.properties` e i file `.jks` sono in `.gitignore`: non vanno pubblicati.
Tutte le versioni devono essere firmate con la **stessa chiave**, altrimenti Android non
installa un aggiornamento sopra la versione precedente.

## Aggiornamenti in app

L'app propone già l'URL del manifest del repo `station-control`; il campo resta
modificabile. In Impostazioni → Aggiornamenti si può incollare anche un altro manifest JSON:

```json
{
  "versionCode": 58,
  "versionName": "1.9.5",
  "apk": "https://github.com/Megaantony00/station-control/releases/download/v1.9.5/StationApp-1.9.5-release.apk",
  "notes": "Novità di questa versione"
}
```

L'app confronta `versionCode`, scarica l'APK e apre l'installer di sistema (la conferma resta
all'utente). Il manifest può stare su GitHub (raw o release) o su qualsiasi server HTTPS.

## Licenza

GPL-3.0, vedi `LICENSE`.






