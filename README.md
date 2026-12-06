# Station Control

![Station Control](docs/hero-flat.png)

App Android **non ufficiale** per gestire la Vodafone Power Station Wi-Fi 6 (SHG3060) sulla
rete di casa. Usa la UI web locale del modem (`http://vodafone.station`), senza cloud Vodafone
e senza l'API con certificato dell'app ufficiale.

![Panoramica dell'app](docs/demo-flat.png)

> **Non affiliata a Vodafone.** "Vodafone" e "Power Station" sono marchi dei rispettivi
> titolari, citati solo per descrivere la compatibilità. Il progetto non include logo, asset,
> stringhe o codice dell'app ufficiale.

## Funzioni

- **Home**: cruscotto con stato, dispositivi online, azioni rapide e anteprima
  dei dispositivi collegati
- **Dispositivi**: rinomina locale, tipo con icona, copia di IP/MAC/IPv6, blocco MAC
  (lista gestita dall'app), unione delle voci doppie per banda, indicazione **Wi-Fi 2.4/5 GHz
  oppure Ethernet**, aggiornamento automatico; se un dispositivo ha Ethernet e Wi-Fi attivi
  insieme compare una volta con **Ethernet + Wi-Fi <banda>**
- **Wi-Fi**: SSID e password 2.4/5 GHz, rete ospiti, band steering con esclusioni,
  programmazione oraria, WPS (on/off e Pair), canale/banda 2.4/5 GHz, pull-to-refresh;
  la card principale passa da 2.4 a 5 GHz con un'animazione flip
- **Rete**: IP pubblico, gateway, DNS (automatico/manuale IPv4+IPv6), rete locale, porte LAN
  con velocità, canali Wi-Fi, firmware, uptime, CPU, memoria, data/ora, seriale; sotto
  **Sistema** ci sono server DHCP (principale/ospiti) e risparmio energetico LED; DynDNS,
  Wake-on-LAN, DMZ, protezione DoS e log eventi sono in sezioni a tendina
- **Sicurezza**: firewall, ping, UPnP, port forwarding; controllo accessi e port triggering
  (implementati, ma il firmware attuale non li persiste)
- **Manutenzione**: riavvio della Station, log eventi
- **WebView integrata** per le pagine non ancora native, con login automatico e menu
- **Extra**: tema sistema/chiaro/scuro, lingua sistema/italiano/inglese, aggiornamenti in app
  con note cumulative e SHA-256, backup delle impostazioni locali e backup completo cifrato
  con credenziali, profili casa/fuori casa con VPN
- **Più Station (opzionale)**: attivando l'apposita voce nelle Impostazioni si possono
  salvare due o più Station (host e credenziali) e passare dall'una all'altra dalla barra
  in alto. All'avvio l'app riconosce la Station a cui è connesso il dispositivo; nei
  Dispositivi puoi vedere solo la Station attiva o **Tutta la LAN**. La vista “Tutta la LAN”
  aggiorna l'altra Station ogni 60 secondi mentre è aperta. È disattivato di default. Gli
  URL rapidi sono `vodafone.station` e `192.168.1.1`; il riquadro tratteggiato `+` permette
  di aggiungere un URL personalizzato.

## Limiti noti

- **Controllo accessi e port triggering**: sul firmware `XS6_4.4.01.03` le API restituiscono
  liste vuote e le scritture non persistono; l'app lo segnala.
- **DNS manuale e canale/banda Wi-Fi**: il firmware può ignorare la modifica; l'app rilegge
  e segnala l'errore invece di mostrare un falso successo.
- **Potenza Wi-Fi**: non è esposta dal firmware; l'app permette di cambiare canale e banda.
- **Device Boost e QoS**: non disponibili dalla UI web locale. La pagina QoS del firmware è
  vuota e Device Boost richiede il pairing con certificato/cloud dell'app ufficiale.
- **Dispositivi Ethernet senza nome**: quando una Station li vede solo attraverso l'altra
  (uplink LAN) vengono nascosti, per non mostrare il MAC come nome. Restano visibili nella
  Station a cui sono realmente collegati, se il firmware ne espone il nome.
- **Stato Ethernet**: il firmware non espone on/off per le voci Ethernet; una voce può restare
  visibile per qualche minuto dopo lo scollegamento. Per il Wi-Fi l'app usa lo stato on/off.
- **Notifiche**: non incluse in questa versione.

## Requisiti

- Android 8.0 o successivo (minSdk 26)
- Firmware SHG3060 (serie `XS6_*`)
- Telefono o tablet sulla stessa rete della Station

## Build

Debug:

    ./gradlew :app:assembleDebug

Per una release firmata:

1. crea una chiave una volta sola:

        keytool -genkeypair -v -keystore station-control.jks -alias station-control \
          -keyalg RSA -keysize 4096 -validity 10000

2. copia `keystore.properties.example` in `keystore.properties` e compila i valori;
3. esegui:

        ./gradlew :app:assembleRelease

`keystore.properties` e i file `.jks` sono in `.gitignore`: non vanno pubblicati.
Tutte le versioni devono essere firmate con la **stessa chiave**, altrimenti Android non
installa un aggiornamento sopra la versione precedente.

## Aggiornamenti in app

L'app propone già l'URL del manifest del repo `station-control`; il campo resta
modificabile. In Impostazioni → Aggiornamenti si può incollare anche un altro manifest JSON:

```json
{
  "versionCode": 60,
  "versionName": "1.10.0",
  "apk": "https://github.com/Megaantony00/station-control/releases/download/v1.10.0/StationApp-1.10.0-release.apk",
  "sha256": "95e42fd4ca38c91b22ed4189446de6e86d681aaa77db6411660a27f2f0212689",
  "notes": "Novità dell'ultima versione",
  "releases": [
    {"versionCode": 60, "versionName": "1.10.0", "notes": "Novità 1.10.0"},
    {"versionCode": 59, "versionName": "1.9.6", "notes": "Novità 1.9.6"}
  ]
}
```

L'app confronta `versionCode`, unisce le note di tutte le release più recenti di quella
installata, scarica l'APK, verifica lo **SHA-256** e apre l'installer di sistema (la conferma
resta all'utente). Un hash mancante o diverso interrompe l'installazione. Il manifest può
stare su GitHub (raw o release) o su qualsiasi server HTTPS.

## Backup completo

In Impostazioni → **Backup completo** si esporta un file JSON cifrato (AES-GCM, password
PBKDF2 scelta dall'utente) che contiene Station attiva, profili multipli, URL personalizzati,
lingua, tema, nomi, tipi e lista bloccata. Serve per migrare da debug a release senza
reinserire host e credenziali: esporta prima di disinstallare, reinstalla la release e usa
**Importa tutto** con la stessa password. Il file non è leggibile senza password.

## Licenza

GPL-3.0, vedi `LICENSE`.







