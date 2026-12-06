import SwiftUI

/// The new device: shows a code, then receives keys, add-ons, settings, library and history.
struct ReceiveSetupView: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var connect: ConnectService

    var body: some View {
        SettingsPage(title: "Set up from another device") {
            Section {
                VStack(spacing: 14) { content }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 18)
                    .multilineTextAlignment(.center)
            } header: { Text("This device: \(connect.identity.name)") } footer: {
                Text("Brings your keys, logins, add-ons, settings, library and history from a phone or tablet that already has Dipash (Android, iPhone or iPad), over this Wi-Fi. Encrypted end to end, no account. Keys replace this device's; library, history and add-ons are added.")
            }
        }
        .onAppear { connect.awaitSetup() }
        .onDisappear { connect.stopAwaitingSetup() }
    }

    @ViewBuilder private var content: some View {
        switch (connect.setup, connect.pairing) {
        case (.receiving(let from), _):
            Text("Receiving from \(from)…").font(.headline)
            ProgressView()
        case (.done(_, let summary), _):
            Image(systemName: "checkmark.circle.fill").font(.system(size: 44)).foregroundStyle(Theme.gold)
            Text("All set").font(.title2.bold())
            Text(summary).foregroundStyle(Theme.secondary)
        case (.failed(let reason), _):
            Text(reason).foregroundStyle(.red)
            Text("Go back and open this screen again to retry.").font(.footnote).foregroundStyle(Theme.secondary)
        case (_, .showCode(let code, let peer)):
            Text("Type this code on \(peer)").foregroundStyle(Theme.secondary)
            Text(String(code.prefix(3)) + " " + String(code.suffix(3))).font(.system(size: 46, weight: .bold, design: .rounded)).monospacedDigit()
            Text("Only set up from devices you own.").font(.footnote).foregroundStyle(Theme.secondary)
        case (_, .paired(let peer)):
            Text("Paired with \(peer). Waiting for it to send…")
            ProgressView()
        default:
            if case .failed(let r) = connect.pairing { Text(r).foregroundStyle(.red) }
            Text("On the device that's already set up, open Settings → Sync & backup → Send my setup to another device, and choose \(connect.identity.name). A code appears here; type it there.")
            ProgressView()
            Text(connect.listening ? "Waiting for 10 minutes while this screen is open." : "Getting ready… If this stays, allow Local Network for Dipash in iOS Settings → Privacy.")
                .font(.footnote).foregroundStyle(Theme.secondary)
        }
    }
}

/// The device that's already set up: choose the new one, type its code, send.
struct SendSetupView: View {
    @EnvironmentObject var app: AppModel
    @ObservedObject var connect: ConnectService
    @State private var busy: String?
    @State private var message: String?
    @State private var confirm: NearbyDevice?
    @State private var pending: ConnectClient.PendingPairing?
    @State private var pendingDevice: NearbyDevice?
    @State private var code = ""

    var body: some View {
        SettingsPage(title: "Send my setup") {
            if let m = message { Section { Text(m) } }
            Section {
                if connect.nearby.isEmpty {
                    HStack(spacing: 12) {
                        ProgressView()
                        Text("Looking… On the new device, open Settings → Sync & backup → Set up from another device.").font(.footnote).foregroundStyle(Theme.secondary)
                    }
                }
                ForEach(connect.nearby) { d in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(d.name)
                            Text(d.paired ? "Paired" : "You'll type a code it shows").font(.caption).foregroundStyle(Theme.secondary)
                        }
                        Spacer()
                        if busy == d.id { ProgressView() } else { Button("Send") { confirm = d }.disabled(busy != nil) }
                    }
                }
            } header: { Text("Choose the new device") } footer: {
                Text("Sends your keys, logins, add-ons, settings, library and history. Only send to devices you own.")
            }
        }
        .onAppear { connect.startBrowsing() }
        .onDisappear { connect.stopBrowsing(); pending?.cancel() }
        .confirmationDialog(confirm.map { "Send to \($0.name)?" } ?? "", isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } }), titleVisibility: .visible) {
            Button("Send keys, add-ons and library") { if let d = confirm { start(d) } }
        } message: { Text("\(confirm?.name ?? "It") gets working copies of your keys and logins.") }
        .alert("Pair with \(pendingDevice?.name ?? "")", isPresented: Binding(get: { pending != nil }, set: { if !$0 { pending?.cancel(); pending = nil } })) {
            TextField("6-digit code", text: $code).keyboardType(.numberPad)
            Button("Pair and send") { submit() }
            Button("Cancel", role: .cancel) { pending?.cancel(); pending = nil; busy = nil }
        } message: { Text("Type the code shown on \(pendingDevice?.name ?? "the other device").") }
    }

    private func start(_ d: NearbyDevice) {
        busy = d.id; message = nil; code = ""
        Task {
            if d.paired { await deliver(d); return }
            do { pendingDevice = d; pending = try await connect.beginPairing(d) }
            catch { message = error.localizedDescription; busy = nil }
        }
    }

    private func submit() {
        guard let p = pending, let d = pendingDevice else { return }
        pending = nil
        Task {
            guard await connect.confirmPairing(p, code: code) else { message = "The code didn't match. Choose \(d.name) again for a new code."; busy = nil; return }
            await deliver(d)
        }
    }

    private func deliver(_ d: NearbyDevice) async {
        do { message = try await connect.sendSetup(to: d) } catch { message = error.localizedDescription }
        busy = nil
    }
}

/// The sync file and key vault in the user's own WebDAV/Nextcloud folder or Dropbox: same file as Android.
struct SyncFileView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    @State private var dropbox = false
    @State private var folder = ""
    @State private var user = ""
    @State private var pass = ""
    @State private var phrase = ""
    @State private var keys = true
    @State private var appKey = ""
    @State private var signIn: Dropbox.SignIn?
    @State private var dropboxCode = ""
    @State private var busy = false
    @State private var message: String?
    @State private var refresh = 0

    var body: some View {
        SettingsPage(title: "Sync file and key vault") {
            let _ = refresh
            if let m = message { Section { Text(m) } }
            if let c = app.syncFile.config {
                Section {
                    Text(c.whereText).font(.footnote)
                    Toggle("Include keys", isOn: Binding(get: { c.keys }, set: { on in run { try await app.syncFile.setKeys(on) } })).disabled(busy)
                    Button { run { try await app.syncFile.sync() } } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Sync now")) }.disabled(busy)
                    Button("Turn off", role: .destructive) { app.syncFile.clear(); refresh += 1 }
                } footer: {
                    Text("Include keys puts your debrid, TMDB and other keys and logins, add-ons and settings in the file too. A change on one device reaches the others at their next sync; the newest change wins. Also syncs when Dipash opens, at most every 15 minutes.")
                }
            } else {
                Section {
                    Picker("Where", selection: $dropbox) { Text("WebDAV / Nextcloud").tag(false); Text("Dropbox").tag(true) }.pickerStyle(.segmented)
                    if !dropbox {
                        TextField("Folder address", text: $folder).textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                        TextField("User name", text: $user).textInputAutocapitalization(.never).autocorrectionDisabled()
                        SecureField("Password or app password", text: $pass)
                    } else if signIn == nil && !app.syncFile.dropbox.connected {
                        TextField("Dropbox app key", text: $appKey).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Button("Sign in to Dropbox") {
                            do { let s = try app.syncFile.dropbox.start(appKey); signIn = s; openURL(s.url) } catch { message = error.localizedDescription }
                        }.disabled(appKey.isEmpty)
                    } else if signIn != nil {
                        TextField("Code from Dropbox", text: $dropboxCode).textInputAutocapitalization(.never).autocorrectionDisabled()
                    } else {
                        Text("Signed in to Dropbox.").foregroundStyle(Theme.secondary)
                    }
                } footer: {
                    Text(dropbox
                         ? "Dipash uses a Dropbox app that belongs to you, so no one else holds a key to your Dropbox. Once: at dropbox.com/developers create an app with Scoped access and App folder, tick files.content.read and files.content.write under Permissions, and copy its App key here. After you allow access, Dropbox shows a code: paste it here."
                         : "No server of your own? Koofr gives a free WebDAV folder.")
                }
                if !dropbox || signIn != nil || app.syncFile.dropbox.connected {
                    Section {
                        SecureField("Sync passphrase (8+ characters)", text: $phrase)
                        Toggle("Include keys, add-ons and settings", isOn: $keys)
                        Button { turnOn() } label: { busy ? AnyView(ProgressView()) : AnyView(Text("Turn on")) }
                            .disabled(busy || phrase.count < SyncCodec.minPassphrase || (!dropbox && folder.isEmpty) || (dropbox && signIn != nil && dropboxCode.isEmpty))
                    } footer: {
                        Text("Already using a sync file on another device? Enter the same place and passphrase and this device gets everything in it. The passphrase can't be recovered; the cloud only ever sees scrambled bytes.")
                    }
                }
            }
        }
        .onAppear { dropbox = app.syncFile.dropbox.connected; appKey = app.syncFile.dropbox.appKey ?? "" }
    }

    private func turnOn() {
        run {
            if dropbox {
                if let s = signIn { signIn = nil; try await app.syncFile.dropbox.finish(s, code: dropboxCode) }
                return try await app.syncFile.setUpDropbox(passphrase: phrase, keys: keys)
            }
            return try await app.syncFile.setUp(folder: folder, user: user, password: pass, passphrase: phrase, keys: keys)
        }
    }

    private func run(_ work: @escaping () async throws -> String) {
        busy = true; message = nil
        Task {
            do { message = try await work() } catch { message = error.localizedDescription }
            app.secretsChanged()
            busy = false
            refresh += 1
        }
    }
}
