// Finta Vodafone Station per sviluppare senza router.
// Uso: node server.mjs   → http://localhost:8080/api/v1/...
import http from 'node:http';

const state = {
  deviceInfo: {
    hardwareModel: 'Vodafone Station 6', manufacturer: 'Sercomm',
    serialNumber: 'SA1A24A000123', firmwareVersion: '4.12.4',
    macAddress: 'A4:2B:8C:11:22:33', isPaired: true,
    wanConnectionIP: '93.42.18.77', wanConnectionType: 'PPPoE',
    ipv6Address: '2001:b07:5d2c:9f10::1',
  },
  wifiAp: [
    { id: 0, ssid: 'Vodafone-MiaCasa', key: 'Privata2026!', securityMode: 'WPA2_PSK', status: true, ssidAdvertisement: true, wpsStatus: false, splitStatus: false },
    { id: 1, ssid: 'Vodafone-MiaCasa-5G', key: 'Privata2026!', securityMode: 'WPA3_PSK', status: true, ssidAdvertisement: true, wpsStatus: false, splitStatus: false },
  ],
  guest: { ssid: 'Vodafone-Ospiti', key: 'Ospite2026', status: false, numberOfHosts: 0, expireTimeInSeconds: 0, availableDurations: '3600,7200,14400,28800,86400' },
  radio: [
    { id: 0, channel: 6, autoChannel: true, channels: '1,2,3,4,5,6,7,8,9,10,11,12,13', macAddress: 'A4:2B:8C:11:22:34', totalAssociations: 4 },
    { id: 1, channel: 44, autoChannel: true, channels: '36,40,44,48,52,56,60,64,100,104,108,112,116,120,124,128,132,136,140', macAddress: 'A4:2B:8C:11:22:35', totalAssociations: 6 },
  ],
  devices: [
    { macAddress: 'F0:18:98:AA:BB:01', deviceName: 'iPhone di Antonio', ipAddress: '192.168.0.12', status: true, band: '5GHz', deviceType: 'Smartphone', signalStrength: -48, lastConnection: 'adesso' },
    { macAddress: 'D8:3A:DD:CC:DD:02', deviceName: 'MacBook Pro', ipAddress: '192.168.0.15', status: true, band: '5GHz', deviceType: 'Computer', signalStrength: -55, lastConnection: 'adesso' },
    { macAddress: '74:AC:B9:EE:FF:03', deviceName: 'TV LG Salotto', ipAddress: '192.168.0.22', status: true, band: '2.4GHz', deviceType: 'TV', signalStrength: -63, lastConnection: 'adesso' },
    { macAddress: 'B8:27:EB:12:34:04', deviceName: 'Raspberry Pi', ipAddress: '192.168.0.30', status: false, band: '2.4GHz', deviceType: 'Computer', signalStrength: -71, lastConnection: '2 ore fa' },
  ],
  led: { ledTop: 'ENABLED', ledBottom: 'ENABLED', status: 'ENABLED' },
  identification: { manufacturer: 'Sercomm', productClass: 'Vodafone Station 6', serialNumber: 'SA1A24A000123' },
};

const routes = {
  'GET /api/v1/Identification': () => state.identification,
  'GET /api/v1/DeviceInfo': () => state.deviceInfo,
  'GET /api/v1/WiFi/AP': () => state.wifiAp,
  'GET /api/v1/WiFi/Guest': () => state.guest,
  'GET /api/v1/WiFi/Radio': () => state.radio,
  'GET /api/v1/Devices': () => ({ isMacFilterEnable: false, isMacFilterBlackList: false, deviceList: state.devices }),
  'GET /api/v1/LED': () => state.led,
};

function applyPut(path, body) {
  if (path === '/api/v1/WiFi/AP') {
    const i = state.wifiAp.findIndex((a) => a.id === body.id);
    if (i >= 0) Object.assign(state.wifiAp[i], body);
    return { result: 'ok' };
  }
  if (path === '/api/v1/WiFi/Guest') { Object.assign(state.guest, body); return { result: 'ok' }; }
  if (path === '/api/v1/WiFi/Radio') {
    const i = state.radio.findIndex((r) => r.id === body.id);
    if (i >= 0) Object.assign(state.radio[i], body);
    return { result: 'ok' };
  }
  if (path === '/api/v1/LED') {
    state.led = { ledTop: body.status ? 'ENABLED' : 'DISABLED', ledBottom: body.status ? 'ENABLED' : 'DISABLED', status: body.status ? 'ENABLED' : 'DISABLED' };
    return { result: 'ok' };
  }
  return { result: 'ok' };
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://localhost');
  const key = `${req.method} ${url.pathname}`;
  const send = (code, obj) => {
    res.writeHead(code, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(obj));
  };

  if (req.method === 'GET' && routes[key]) return send(200, routes[key]());

  if (req.method === 'PUT') {
    let raw = '';
    req.on('data', (c) => { raw += c; });
    req.on('end', () => {
      let body = {};
      try { body = JSON.parse(raw || '{}'); } catch { /* ignore */ }
      console.log('[PUT]', url.pathname, raw);
      send(200, applyPut(url.pathname, body));
    });
    return;
  }

  if (req.method === 'GET' && url.pathname === '/') {
    return send(200, { station: 'mock', endpoints: Object.keys(routes) });
  }
  send(404, { error: 'not found', path: url.pathname, method: req.method });
});

const port = Number(process.env.PORT || 8080);
server.listen(port, '0.0.0.0', () => {
  console.log(`Mock Station su http://localhost:${port}`);
});
