const { contextBridge, ipcRenderer } = require('electron');

const version = (process.argv.find((a) => a.startsWith('--cp-version=')) ?? '=0.0').split('=')[1];
contextBridge.exposeInMainWorld('cpDesktop', version.split('.').slice(0, 2).join('.'));
contextBridge.exposeInMainWorld('cpBackup', (json) => ipcRenderer.send('backup', json));
