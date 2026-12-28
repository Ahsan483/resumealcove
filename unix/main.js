// The Mac and Linux version. It shows the app's files from the "www" folder, so it works offline.
const { app, BrowserWindow, Menu, dialog, ipcMain, net, protocol, shell } = require('electron');
const fs = require('fs');
const path = require('path');
const { pathToFileURL } = require('url');

const name = app.getName();
const id = name.toLowerCase();
// Saved data belongs to this address and folder. Changing them would make every user start empty,
// so an app that was renamed keeps using its first name here.
const firstName = { payslipalcove: 'PayslipDesk', resumealcove: 'ApplyDesk' }[id] ?? name;
const origin = `app://${firstName.toLowerCase()}`;
const website = 'https://www.codeprojectsofficial.com';
const www = path.join(__dirname, 'www');
const KEEP = 30;

const at = process.argv.indexOf('--selftest');
const testFile = at > 0 ? path.resolve(process.argv[at + 1]) : '';
if (testFile) app.setPath('userData', `${testFile}.data`);
else if (firstName !== name) app.setPath('userData', path.join(app.getPath('appData'), firstName));
const backups = () => (testFile ? `${testFile}.backups` : path.join(app.getPath('documents'), name, 'Backups'));

protocol.registerSchemesAsPrivileged([{ scheme: 'app', privileges: { standard: true, secure: true, supportFetchAPI: true } }]);

let win;
if (!testFile && !app.requestSingleInstanceLock()) app.quit();
else app.whenReady().then(start);

app.on('second-instance', () => {
  if (win?.isMinimized()) win.restore();
  win?.focus();
});
app.on('window-all-closed', () => app.quit());

function outside(address) {
  const url = address.startsWith(`${origin}/`) ? website + address.slice(origin.length) : address;
  if (/^(https?|mailto):/.test(url)) void shell.openExternal(url);
}

function start() {
  protocol.handle('app', (request) => {
    let file = path.normalize(path.join(www, decodeURIComponent(new URL(request.url).pathname)));
    // Pages of the app have no extension: they all start from index.html.
    if (!path.extname(file)) file = path.join(www, 'index.html');
    if (!file.startsWith(www + path.sep) || !fs.existsSync(file)) return new Response('', { status: 404 });
    return net.fetch(pathToFileURL(file).toString());
  });

  // The app sends its data after each save. One file a day is kept, for the last 30 days of use.
  ipcMain.on('backup', (e, json) => {
    if (typeof json !== 'string' || !e.senderFrame?.url.startsWith(`${origin}/`)) return;
    try {
      const folder = backups();
      fs.mkdirSync(folder, { recursive: true });
      const d = new Date();
      const day = [d.getFullYear(), d.getMonth() + 1, d.getDate()].map((n) => String(n).padStart(2, '0')).join('-');
      const file = path.join(folder, `${id}-${day}.json`);
      fs.writeFileSync(`${file}.new`, json);
      fs.renameSync(`${file}.new`, file);
      const old = fs.readdirSync(folder).filter((f) => /^\w+-\d{4}-\d\d-\d\d\.json$/.test(f) && f.startsWith(`${id}-`)).sort().reverse().slice(KEEP);
      for (const f of old) fs.unlinkSync(path.join(folder, f));
    } catch {
      // The app's own copy is saved; the next change tries again.
    }
  });

  if (process.platform === 'darwin') Menu.setApplicationMenu(Menu.buildFromTemplate([{ role: 'appMenu' }, { role: 'editMenu' }, { role: 'windowMenu' }]));
  else Menu.setApplicationMenu(null);

  win = new BrowserWindow({
    width: 1240, height: 820, minWidth: 480, minHeight: 480, title: name, backgroundColor: '#f5f6f7', icon: path.join(__dirname, 'icon.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), additionalArguments: [`--cp-version=${app.getVersion()}`], sandbox: true, contextIsolation: true, devTools: false },
  });
  const page = win.webContents;
  page.setWindowOpenHandler(({ url }) => {
    outside(url);
    return { action: 'deny' };
  });
  page.on('will-navigate', (e) => {
    if (e.url.startsWith(`${origin}/`) || e.url.startsWith(`blob:${origin}`)) return;
    e.preventDefault();
    outside(e.url);
  });
  page.on('will-prevent-unload', (e) => {
    const answer = dialog.showMessageBoxSync(win, { type: 'warning', message: 'You have changes that are not saved. Close anyway?', buttons: ['Close', 'Cancel'], defaultId: 1, cancelId: 1 });
    // Cancelling this event lets the window close.
    if (answer === 0) e.preventDefault();
  });
  void win.loadURL(`${origin}/apps/${id}`).then(() => testFile && test(page));
}

async function test(page) {
  const wait = (ms) => new Promise((r) => setTimeout(r, ms));
  const text = () => page.executeJavaScript(`(document.querySelector('.aw-main')?.innerText ?? '').slice(0, 300)`);
  let ok = false;
  let log = '';
  try {
    let before = '';
    for (let i = 0; i < 60 && before.length < 5; i++) {
      await wait(250);
      before = await text();
    }
    await page.executeJavaScript(`[...document.querySelectorAll('button')].find((b) => /sample (data|picture)/.test(b.textContent)).click()`);
    await wait(3000);
    const after = await text();
    const count = fs.existsSync(backups()) ? fs.readdirSync(backups()).length : 0;
    const version = await page.executeJavaScript('window.cpDesktop');
    // PDFAlcove and ColorAlcove keep no data, so they make no backup.
    ok = before.length > 5 && after !== before && count === (['pdfalcove', 'coloralcove'].includes(id) ? 0 : 1) && /^\d+\.\d+$/.test(version);
    log = `before: ${before}\nafter: ${after}\nbackups: ${count}\nversion: ${version}\npassed: ${ok}`;
  } catch (e) {
    log += `\n${e.stack}`;
  }
  fs.writeFileSync(testFile, log);
  app.exit(ok ? 0 : 1);
}
