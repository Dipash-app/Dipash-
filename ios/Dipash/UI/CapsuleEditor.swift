import SwiftUI

/// Batch F: making or editing a Memory Capsule (iPhone and iPad). One screen, everything optional; Save works once
/// one thing is filled in. A sealed capsule never opens here (it can only be deleted).
struct CapsuleEditor: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.dismiss) private var dismiss
    let title: Title
    let existing: MemoryCapsule?

    @State private var draft: MemoryCapsule
    @State private var finding = false
    @State private var query = ""
    @State private var sealOn = false
    @State private var sealChoice = SealChoice.year
    @State private var sealDate = Calendar.current.date(byAdding: .month, value: 6, to: Date()) ?? Date()

    enum SealChoice: Hashable { case year, date }

    init(title: Title, existing: MemoryCapsule?) {
        self.title = title
        self.existing = existing
        let key = CapsuleMath.showKey(title.id)
        _draft = State(initialValue: existing ?? MemoryCapsule(key: key, title: title.name, type: title.type, year: title.year,
                                                               poster: title.poster, createdAt: 0, updatedAt: 0))
        if let s = existing?.sealedUntil, s > CapsuleMath.ms(Date()) {
            _sealOn = State(initialValue: true)
            _sealChoice = State(initialValue: .date)
            _sealDate = State(initialValue: CapsuleMath.date(s))
        }
    }

    private var moments: [Moment] { app.momentList.filter { CapsuleMath.showKey($0.key) == draft.key } }
    private var cues: [Cue] { app.cues(for: draft.key) }

    var body: some View {
        NavigationStack {
            Form {
                momentSection
                lineSection
                feelingsSection
                ratingSection
                noteSection
                sealSection
            }
            .scrollContentBackground(.hidden)
            .background(Theme.background)
            .navigationTitle(existing == nil ? "Save a memory" : "Edit memory")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save") { save() }.disabled(!draft.hasContent) }
            }
        }
    }

    // ---------- Sections ----------

    private var momentSection: some View {
        Section {
            if moments.isEmpty {
                Text(CapsuleMath.noMoments).font(.footnote).foregroundStyle(Theme.secondary)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(moments) { m in
                            let on = draft.momentId == m.id
                            Button {
                                if on { draft.momentId = nil; draft.momentMs = nil } else { draft.momentId = m.id; draft.momentMs = m.positionMs }
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    Group {
                                        if let img = UIImage(contentsOfFile: app.moments.picture(m.id).path) {
                                            Image(uiImage: img).resizable().scaledToFill()
                                        } else {
                                            Artwork(url: m.backdrop, fallback: m.displayName)
                                        }
                                    }
                                    .frame(width: 140, height: 79)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(on ? Theme.gold : .clear, lineWidth: 3))
                                    Text([CapsuleMath.clock(m.positionMs), m.episodeLine.map { String($0.prefix(12)) }].compactMap { $0 }.joined(separator: " · "))
                                        .font(.caption2.monospacedDigit()).foregroundStyle(on ? Theme.gold : Theme.secondary).lineLimit(1)
                                }
                                .frame(width: 140, alignment: .leading)
                            }
                            .buttonStyle(.plain)
                            .accessibilityAddTraits(on ? .isSelected : [])
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
        } header: { Text("Favourite moment") }
    }

    private var lineSection: some View {
        Section {
            TextField("A line to remember", text: Binding(get: { draft.line ?? "" }, set: { draft.line = $0; draft.lineMs = nil }), axis: .vertical)
                .lineLimit(1...4)
            if let ms = draft.lineMs, !(draft.line ?? "").isEmpty {
                Label("At \(CapsuleMath.clock(ms))", systemImage: "clock").font(.caption).foregroundStyle(Theme.secondary)
            }
            // Only when this title's lines were already read in the player (Find a line); nothing is downloaded here.
            if !cues.isEmpty {
                if finding {
                    TextField("Search the dialogue", text: $query).textInputAutocapitalization(.never).autocorrectionDisabled()
                    let found = DialogueIndex(cues).search(query, limit: 20)
                    ForEach(Array(found.enumerated()), id: \.offset) { _, cue in
                        Button {
                            draft.line = cue.text
                            draft.lineMs = cue.startMs
                            finding = false
                        } label: {
                            HStack(alignment: .firstTextBaseline) {
                                Text(CapsuleMath.clock(cue.startMs)).font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                                Text(PlayerDialogue.highlighted(cue.text, query: query)).foregroundStyle(Theme.text)
                            }
                        }
                    }
                } else {
                    Button { finding = true } label: { Label("Find the line", systemImage: "text.magnifyingglass") }
                }
            }
        } header: { Text("A line to remember") }
    }

    private var feelingsSection: some View {
        Section {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: 8)], alignment: .leading, spacing: 8) {
                ForEach(MemoryCapsule.feelingChoices, id: \.self) { f in
                    let on = draft.feelings.contains(f)
                    Button {
                        if on { draft.feelings.removeAll { $0 == f } }
                        else if draft.feelings.count < MemoryCapsule.maxFeelings { draft.feelings.append(f) }
                    } label: { Chip(text: f, selected: on).frame(maxWidth: .infinity) }
                    .buttonStyle(.plain)
                    .opacity(!on && draft.feelings.count >= MemoryCapsule.maxFeelings ? 0.45 : 1)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            .padding(.vertical, 4)
        } header: { Text("How it made you feel") } footer: { Text("Pick up to 3.") }
    }

    private var ratingSection: some View {
        Section {
            HStack(spacing: 2) {
                ForEach(1...10, id: \.self) { i in
                    Button { draft.rating = i } label: {
                        Image(systemName: i <= (draft.rating ?? 0) ? "star.fill" : "star")
                            .font(.system(size: 20)).foregroundStyle(i <= (draft.rating ?? 0) ? Theme.gold : Theme.secondary)
                            .frame(maxWidth: .infinity, minHeight: 36)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(i) out of 10")
                }
            }
            if let r = draft.rating {
                HStack {
                    Text("\(r)/10").font(.subheadline.weight(.semibold))
                    Spacer()
                    Button("Clear") { draft.rating = nil }
                }
            }
        } header: { Text("Your rating") }
    }

    private var noteSection: some View {
        Section {
            TextEditor(text: Binding(get: { draft.note ?? "" }, set: { draft.note = String($0.prefix(MemoryCapsule.noteMax)) }))
                .frame(minHeight: 120)
                .font(.system(.body, design: .serif).italic())
        } header: { Text("Note to your future self") } footer: {
            Text("\((draft.note ?? "").count)/\(MemoryCapsule.noteMax)")
        }
    }

    private var sealSection: some View {
        Section {
            Toggle("Seal it", isOn: $sealOn)
            if sealOn {
                Picker("Until", selection: $sealChoice) {
                    Text("Until a year from now").tag(SealChoice.year)
                    Text("Until a date").tag(SealChoice.date)
                }
                if sealChoice == .date {
                    DatePicker("Opens on", selection: $sealDate, in: (Calendar.current.date(byAdding: .day, value: 1, to: Date()) ?? Date())..., displayedComponents: .date)
                }
            }
        } header: { Text("Seal it") } footer: {
            Text("While sealed, the capsule stays closed and can't be edited. " + CapsuleMath.sealFootnote)
        }
    }

    private func save() {
        var c = draft
        c.title = title.name
        c.type = title.type
        c.year = title.year ?? c.year
        c.poster = title.poster ?? c.poster
        c.watchedAt = CapsuleMath.watchedAt(c.key, progress: Array(app.library.progress.values)).map(CapsuleMath.ms) ?? c.watchedAt
        if sealOn {
            c.sealedUntil = sealChoice == .year ? CapsuleMath.aYearFromNow() : CapsuleMath.sealUntil(day: sealDate)
        } else {
            c.sealedUntil = nil
        }
        app.saveCapsule(c)
        dismiss()
    }
}

/// "Save a memory of <Title>?" — small, dismissible, shown once per title after it finishes.
struct CapsulePromptCard: View {
    let name: String
    let save: () -> Void
    let notNow: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "sparkles").font(.system(size: 18, weight: .semibold)).foregroundStyle(Theme.gold)
                    .frame(width: 36, height: 36).background(Theme.gold.opacity(0.14), in: Circle())
                Text("Save a memory of \(name)?").font(.headline).foregroundStyle(Theme.text).fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            HStack(spacing: 10) {
                Button(action: save) {
                    Text("Save a memory").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.onGold)
                        .padding(.horizontal, 16).padding(.vertical, 9).background(Theme.gold, in: Capsule())
                }
                .buttonStyle(.plain)
                Button(action: notNow) {
                    Text("Not now").font(.subheadline.weight(.medium)).foregroundStyle(Theme.text)
                        .padding(.horizontal, 16).padding(.vertical, 9).overlay(Capsule().stroke(Theme.divider, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(14)
        .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}
