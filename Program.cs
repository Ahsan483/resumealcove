using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace CodeProjects.Desktop;

/// <summary>
/// Shows one of the free apps in its own window. The app's files are in the "www" folder next to the
/// program, so it opens without an internet connection.
/// </summary>
static class Program
{
    public static readonly string Name = Application.ProductName;
    public static readonly string Id = Name.ToLowerInvariant();
    /// <summary>The first name of an app that was renamed. Its saved data still belongs to that name.</summary>
    public static readonly string FirstName = Name switch { "PayslipAlcove" => "PayslipDesk", "ResumeAlcove" => "ApplyDesk", _ => Name };
    public static readonly string Folder = AppDomain.CurrentDomain.BaseDirectory;

    [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr window);
    [DllImport("user32.dll")] static extern bool ShowWindow(IntPtr window, int command);
    [DllImport("user32.dll")] static extern bool IsIconic(IntPtr window);

    [STAThread]
    static int Main(string[] args)
    {
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);

        // --selftest <result file>: opens the app with empty data, tries it and closes. Used by the build.
        if (args.Length == 2 && args[0] == "--selftest")
        {
            var test = new MainForm(args[1]);
            Application.Run(test);
            return test.TestPassed ? 0 : 1;
        }

        using var single = new Mutex(true, "CodeProjects." + Name, out var first);
        if (!first)
        {
            // Two windows would overwrite each other's data, so bring the open one to the front.
            using var me = Process.GetCurrentProcess();
            var open = Process.GetProcessesByName(me.ProcessName).FirstOrDefault(p => p.Id != me.Id && p.MainWindowHandle != IntPtr.Zero);
            if (open != null)
            {
                if (IsIconic(open.MainWindowHandle)) ShowWindow(open.MainWindowHandle, 9);
                SetForegroundWindow(open.MainWindowHandle);
            }
            return 0;
        }
        Application.Run(new MainForm(null));
        return 0;
    }
}

sealed class MainForm : Form
{
    const string Website = "https://www.codeprojectsofficial.com";
    const int BackupsToKeep = 30;

    // Saved data belongs to this address. Changing it would make every user start empty.
    static readonly string Origin = "https://" + Program.FirstName.ToLowerInvariant() + ".example";
    static readonly string Www = Path.GetFullPath(Path.Combine(Program.Folder, "www"));

    static readonly Dictionary<string, string> Types = new(StringComparer.OrdinalIgnoreCase)
    {
        [".html"] = "text/html; charset=utf-8", [".js"] = "text/javascript; charset=utf-8", [".mjs"] = "text/javascript; charset=utf-8",
        [".css"] = "text/css; charset=utf-8", [".json"] = "application/json", [".wasm"] = "application/wasm",
        [".woff2"] = "font/woff2", [".png"] = "image/png", [".webp"] = "image/webp", [".svg"] = "image/svg+xml",
    };

    readonly WebView2 view = new() { Dock = DockStyle.Fill };
    readonly string? testFile;
    string? lastBackup;

    public bool TestPassed { get; private set; }

    string DataFolder => testFile == null
        ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Code Projects", Program.FirstName)
        : testFile + ".data";

    string BackupFolder => testFile == null
        ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), Program.Name, "Backups")
        : testFile + ".backups";

    public MainForm(string? testFile)
    {
        this.testFile = testFile;
        Text = Program.Name;
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        AutoScaleDimensions = new SizeF(96, 96);
        AutoScaleMode = AutoScaleMode.Dpi;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(1240, 800);
        MinimumSize = new Size(480, 480);
        BackColor = Color.FromArgb(244, 246, 247);
        Controls.Add(view);
        Load += async (_, _) => await Open();
        FormClosing += AskBeforeClosing;
    }

    async Task Open()
    {
        try
        {
            var environment = await CoreWebView2Environment.CreateAsync(null, DataFolder);
            await view.EnsureCoreWebView2Async(environment);
        }
        catch (WebView2RuntimeNotFoundException)
        {
            if (MessageBox.Show(Program.Name + " needs Microsoft Edge WebView2, which is missing on this computer. Open Microsoft's download page?",
                    Program.Name, MessageBoxButtons.YesNo, MessageBoxIcon.Information) == DialogResult.Yes)
                OpenOutside("https://developer.microsoft.com/microsoft-edge/webview2/#download");
            Close();
            return;
        }
        catch (Exception e)
        {
            if (testFile != null) File.WriteAllText(testFile, "could not open: " + e);
            else MessageBox.Show(Program.Name + " could not start.\n\n" + e.Message, Program.Name, MessageBoxButtons.OK, MessageBoxIcon.Error);
            Close();
            return;
        }

        var core = view.CoreWebView2;
        core.Settings.AreDevToolsEnabled = false;
        core.Settings.IsStatusBarEnabled = false;
        core.Settings.IsGeneralAutofillEnabled = false;
        core.Settings.IsPasswordAutosaveEnabled = false;
        core.AddWebResourceRequestedFilter(Origin + "/*", CoreWebView2WebResourceContext.All);
        core.WebResourceRequested += (_, e) => e.Response = Answer(core, new Uri(e.Request.Uri));
        core.WebMessageReceived += (_, e) =>
        {
            if (e.Source.StartsWith(Origin + "/", StringComparison.Ordinal)) SaveBackup(e.TryGetWebMessageAsString());
        };
        core.NavigationStarting += (_, e) =>
        {
            // The window shows only the app. Everything else opens in the normal browser.
            if (e.Uri.StartsWith(Origin + "/", StringComparison.Ordinal) || e.Uri.StartsWith("blob:" + Origin, StringComparison.Ordinal)) return;
            e.Cancel = true;
            OpenOutside(e.Uri);
        };
        core.NewWindowRequested += (_, e) =>
        {
            e.Handled = true;
            OpenOutside(e.Uri.StartsWith(Origin + "/", StringComparison.Ordinal) ? Website + e.Uri.Substring(Origin.Length) : e.Uri);
        };
        await core.AddScriptToExecuteOnDocumentCreatedAsync("window.cpDesktop = '" + Version() + "'; window.cpBackup = (json) => chrome.webview.postMessage(json);");
        if (testFile != null) core.NavigationCompleted += async (_, _) => await Test();
        core.Navigate(Origin + "/apps/" + Program.Id);
    }

    static string Version()
    {
        var v = typeof(MainForm).Assembly.GetName().Version;
        return v.Major + "." + v.Minor;
    }

    static CoreWebView2WebResourceResponse Answer(CoreWebView2 core, Uri uri)
    {
        var file = Path.GetFullPath(Path.Combine(Www, Uri.UnescapeDataString(uri.AbsolutePath).TrimStart('/').Replace('/', '\\')));
        // Pages of the app have no extension: they all start from index.html.
        if (Path.GetExtension(file) == "") file = Path.Combine(Www, "index.html");
        if (!file.StartsWith(Www + "\\", StringComparison.OrdinalIgnoreCase) || !File.Exists(file))
            return core.Environment.CreateWebResourceResponse(null, 404, "Not Found", "");
        var type = Types.TryGetValue(Path.GetExtension(file), out var known) ? known : "application/octet-stream";
        return core.Environment.CreateWebResourceResponse(new MemoryStream(File.ReadAllBytes(file)), 200, "OK", "Content-Type: " + type + "\nCache-Control: no-cache");
    }

    static void OpenOutside(string address)
    {
        if (!Uri.TryCreate(address, UriKind.Absolute, out var uri) || !(uri.Scheme is "https" or "http" or "mailto")) return;
        try { Process.Start(new ProcessStartInfo(uri.AbsoluteUri) { UseShellExecute = true }); }
        catch (Exception) { /* no browser is set up */ }
    }

    /// <summary>The app sends its data after each save. One file a day is kept, for the last 30 days of use.</summary>
    void SaveBackup(string json)
    {
        if (json == lastBackup) return;
        lastBackup = json;
        try
        {
            Directory.CreateDirectory(BackupFolder);
            var file = Path.Combine(BackupFolder, Program.Id + "-" + DateTime.Now.ToString("yyyy-MM-dd") + ".json");
            // Written next to it first, so a power cut cannot leave half a file.
            File.WriteAllText(file + ".new", json, new UTF8Encoding(false));
            if (File.Exists(file)) File.Replace(file + ".new", file, null);
            else File.Move(file + ".new", file);
            foreach (var old in Directory.GetFiles(BackupFolder, Program.Id + "-????-??-??.json").OrderByDescending(f => f).Skip(BackupsToKeep))
                File.Delete(old);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            // The app's own copy is saved; the next change tries again.
            lastBackup = null;
        }
    }

    /// <summary>The app sets window.cpUnsaved while closing would lose work.</summary>
    async void AskBeforeClosing(object? sender, FormClosingEventArgs e)
    {
        if (testFile != null || view.CoreWebView2 == null || e.CloseReason != CloseReason.UserClosing) return;
        e.Cancel = true;
        var unsaved = false;
        try
        {
            var answer = view.CoreWebView2.ExecuteScriptAsync("window.cpUnsaved === true");
            unsaved = await Task.WhenAny(answer, Task.Delay(2000)) == answer && answer.Result == "true";
        }
        catch (Exception) { /* the page is gone: nothing to ask */ }
        if (unsaved && MessageBox.Show(this, "You have changes that are not saved. Close anyway?", Program.Name, MessageBoxButtons.YesNo, MessageBoxIcon.Warning) != DialogResult.Yes) return;
        FormClosing -= AskBeforeClosing;
        Close();
    }

    async Task Test()
    {
        const string script = "document.querySelector('.aw-main') ? [document.title, document.querySelector('.aw-main').innerText.slice(0, 200)].join(' | ') : ''";
        var text = "";
        try
        {
            for (var i = 0; i < 40 && text.Length < 5; i++)
            {
                await Task.Delay(250);
                text = (await view.CoreWebView2.ExecuteScriptAsync(script)).Trim('"');
            }
            await view.CoreWebView2.ExecuteScriptAsync("[...document.querySelectorAll('button')].find(b => /sample (data|picture)/.test(b.textContent))?.click()");
            await Task.Delay(2000);
            var after = await view.CoreWebView2.ExecuteScriptAsync(script);
            var backups = Directory.Exists(BackupFolder) ? Directory.GetFiles(BackupFolder, "*.json").Length : 0;
            // PDFAlcove and ColorAlcove keep no data, so they make no backup.
            TestPassed = text.StartsWith(Program.Name, StringComparison.Ordinal) && after.Trim('"') != text && backups == (Program.Id is "pdfalcove" or "coloralcove" ? 0 : 1);
            text += "\nafter the sample: " + after + "\nbackups: " + backups + "\npassed: " + TestPassed;
        }
        catch (Exception e) { text += "\n" + e; }
        File.WriteAllText(testFile!, text);
        Close();
    }
}
