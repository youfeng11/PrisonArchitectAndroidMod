package com.paradoxplaza.prisonarchitect.patools;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class VerifyNativeModStore {
    public static void main(String[] arguments) throws IOException {
        Path files = Paths.get(arguments[0]);
        VerifyModDlcWarning.verify(files);
        verifyDlcApproval(Files.createDirectory(files.resolve("dlc-approval")));
        verifyWorkshopApproval(Files.createDirectory(files.resolve("workshop-approval")));
        Path atomicTarget = files.resolve("atomic-write-check.txt");
        Files.write(atomicTarget, "original".getBytes(StandardCharsets.UTF_8));
        ModFilesKt.writeAtomically(atomicTarget, "replacement".getBytes(StandardCharsets.UTF_8));
        require(read(atomicTarget).equals("replacement"));
        Files.delete(atomicTarget);
        // Force rename failure after staging completed and verify it is cleaned up.
        Files.createDirectory(atomicTarget);
        Path retained = atomicTarget.resolve("original.txt");
        Files.write(retained, "original".getBytes(StandardCharsets.UTF_8));
        try {
            ModFilesKt.writeAtomically(atomicTarget, "replacement".getBytes(StandardCharsets.UTF_8));
            throw new AssertionError("A nonempty directory was overwritten");
        } catch (IOException expected) {
            require(read(retained).equals("original"));
        }
        try (java.util.stream.Stream<Path> entries = Files.list(files)) {
            require(entries.noneMatch(path -> path.getFileName().toString().startsWith(".patools-write-")));
        }
        Files.delete(retained);
        Files.delete(atomicTarget);
        Path freshFiles = Files.createDirectory(files.resolve("fresh-install"));
        NativeModStore freshStore = new NativeModStore(freshFiles);
        require(!Files.exists(freshFiles.resolve("mods")) && freshStore.list().isEmpty());
        require(freshStore.install(zip("outer/manifest.txt", "outer/data/scripts/Test.lua")).equals("Test Mod"));
        require(Files.isDirectory(freshFiles.resolve("mods")) && freshStore.list().size() == 1);
        freshStore.remove(freshStore.list().get(0));
        Files.delete(freshFiles.resolve("mods"));
        Files.write(freshFiles.resolve("mods"), new byte[] {1});
        try {
            freshStore.install(zip("outer/manifest.txt", "outer/data/scripts/Test.lua"));
            throw new AssertionError("A regular file was accepted as the mods directory");
        } catch (IOException expected) {
            require(Files.isRegularFile(freshFiles.resolve("mods")));
            require(read(freshFiles.resolve("patools-active-mods.txt")).isEmpty());
        }
        try (java.util.stream.Stream<Path> entries = Files.list(freshFiles)) {
            require(entries.noneMatch(path -> path.getFileName().toString().startsWith(".patools-mod-")));
        }
        java.util.List<String> stages = new java.util.ArrayList<>();
        NativeModStore store = new NativeModStore(files, stages::add);
        Files.write(files.resolve("preferences.txt"), "Mods \"Legacy Mod\"\n".getBytes(StandardCharsets.UTF_8));
        Path legacy = Files.createDirectories(files.resolve("mods/legacy"));
        Files.write(legacy.resolve("manifest.txt"), "Name \"Legacy Mod\"\n".getBytes(StandardCharsets.UTF_8));
        require(store.list().get(0).enabled);

        String name = store.install(zip("outer/Manifest.txt", "outer/Data/language/de/manifest.txt", "outer/Data/scripts/Test.lua"));
        require(name.equals("Test Mod"));
        require(stages.equals(Arrays.asList("COPY_ARCHIVE", "SCAN_ARCHIVE", "EXTRACT_FILES",
                "REPAIR_MATERIALS", "READ_MANIFEST", "CHECK_INSTALLED", "COMMIT_MOD")));
        stages.clear();
        require(read(files.resolve("patools-active-mods.txt")).equals("Legacy Mod,Test Mod"));
        NativeModStore.InstalledMod test = store.list().get(1);
        require(test.enabled && read(test.directory.resolve("data/scripts/Test.lua")).equals("data"));
        require(read(test.directory.resolve("manifest.txt")).equals("Name \"Test Mod\"\n"));
        require(Files.isRegularFile(test.directory.resolve("data/language/de/manifest.txt")));
        Path selection = files.resolve("patools-active-mods.txt");
        Files.write(selection, "Legacy Mod,Absent Mod,Test Mod".getBytes(StandardCharsets.UTF_8));
        require(store.listByPriority().get(0).name.equals(name));
        store.moveToPriority(test.name, 1);
        require(read(selection).equals("Test Mod,Absent Mod,Legacy Mod"));
        require(store.list().get(0).name.equals(name));
        store.moveToPriority(test.name, 1);
        require(read(selection).equals("Test Mod,Absent Mod,Legacy Mod"));
        try {
            store.install(zip("outer/manifest.txt", "outer/Thumbnail.PNG", "outer/data/scripts/New.lua"));
            throw new AssertionError("Duplicate archive silently replaced installed data");
        } catch (NativeModStore.DuplicateModException expected) {
            require(expected.name.equals(name));
            require(Files.isRegularFile(test.directory.resolve("data/scripts/Test.lua")));
        }
        require(name.equals(store.update(zip("outer/manifest.txt", "outer/Thumbnail.PNG", "outer/data/scripts/New.lua"), name)));
        require(Files.isRegularFile(test.directory.resolve(NativeModStore.THUMBNAIL)));
        require(read(selection).equals("Test Mod,Absent Mod,Legacy Mod"));
        store.moveToPriority(test.name, 0);
        require(read(selection).equals("Legacy Mod,Absent Mod,Test Mod"));
        require(store.list().get(1).loadPosition == 2);
        require(!Files.exists(test.directory.resolve("data/scripts/Test.lua")));
        require(Files.isRegularFile(test.directory.resolve("data/scripts/New.lua")));
        try {
            store.update(zip("outer/manifest.txt", "outer/data/scripts/Wrong.lua"), "Legacy Mod");
            throw new AssertionError("Mismatched update was accepted");
        } catch (NativeModStore.InvalidModException expected) {
            require(Files.isRegularFile(test.directory.resolve("data/scripts/New.lua")));
        }
        try {
            store.update(zip("outer/manifest.txt", "outer/../invalid"), name);
            throw new AssertionError("Invalid update was accepted");
        } catch (NativeModStore.InvalidModException expected) {
            require(Files.isRegularFile(test.directory.resolve("data/scripts/New.lua")));
            require(read(selection).equals("Legacy Mod,Absent Mod,Test Mod"));
        }
        store.setEnabled(test, false);
        require(name.equals(store.update(zip("outer/manifest.txt", "outer/data/scripts/Test.lua"), name)));
        require(!Files.exists(test.directory.resolve(NativeModStore.THUMBNAIL)));
        require(!store.list().get(1).enabled && read(selection).equals("Legacy Mod,Absent Mod"));
        store.moveToPriority(test.name, 0);
        require(read(selection).equals("Legacy Mod,Absent Mod"));
        Path interrupted = files.resolve("patools-mod-backups").resolve(test.directory.getFileName());
        Files.move(test.directory, interrupted);
        require(new NativeModStore(files).list().size() == 2);
        require(Files.isRegularFile(test.directory.resolve("data/scripts/Test.lua")) && !Files.exists(interrupted));
        Files.createDirectory(interrupted);
        Files.copy(test.directory.resolve("manifest.txt"), interrupted.resolve("manifest.txt"));
        require(new NativeModStore(files).list().size() == 2);
        require(Files.isRegularFile(test.directory.resolve("data/scripts/Test.lua")) && !Files.exists(interrupted));
        store.remove(test);
        require(!Files.exists(test.directory));

        String translation = store.install(zip("outer/Data/Language/Manifest.txt",
                "outer/Data/Language/base-language.txt", "outer/data/language/german/base-language.txt"));
        require(translation.equals("Test Translation"));
        NativeModStore.InstalledMod language = store.list().get(1);
        require(language.enabled && read(language.directory.resolve("manifest.txt")).startsWith("Name \"Test Translation\""));
        require(read(language.directory.resolve("data/language/manifest.txt")).contains("ThumbnailSprite"));
        require(read(language.directory.resolve("data/language/base-language.txt")).equals("data"));
        require(Files.isRegularFile(language.directory.resolve("data/language/german/base-language.txt")));
        store.remove(language);
        require(store.list().size() == 1);

        String nested = "BEGIN Object\n"
                + "    Name Banner\n"
                + "    BEGIN Sprite\n        x 0\n        y 3\n        w 4\n        h 1\n"
                + "    BEGIN Sprite\n        x 0\n        y 3\n        w 4\n        h 1\n"
                + "        RotateType 4\n"
                + "    END\n"
                + "BEGIN Object\n    Name Second\n    Sprite Banner\nEND\n";
        String nestedName = store.install(archive(new String[] {"nested/manifest.txt", "nested/data/materials.txt"},
                new String[] {"Name \"Nested Sprites\"\n", nested}));
        require(nestedName.equals("Nested Sprites"));
        NativeModStore.InstalledMod nestedMod = store.list().get(1);
        String nestedMaterials = read(nestedMod.directory.resolve("data/materials.txt"));
        require(count(nestedMaterials, "BEGIN Sprite") == 1);
        require(count(nestedMaterials, "BEGIN Object") == 2);
        require(nestedMaterials.contains("RotateType 4") && nestedMaterials.contains("Second"));
        require(balanced(nestedMaterials));
        // A repaired definition has no nested sprite left to merge.
        require(MaterialDefinitionRepair.repairNestedSprites(
                nestedMaterials.getBytes(StandardCharsets.UTF_8)) == null);
        // Different rectangles describe distinct sprites, so the file stays as delivered.
        String conflicting = "BEGIN Object\n    BEGIN Sprite\n        x 0\n        y 1\n"
                + "    BEGIN Sprite\n        x 5\n        y 1\n    END\nEND\n";
        require(MaterialDefinitionRepair.repairNestedSprites(
                conflicting.getBytes(StandardCharsets.UTF_8)) == null);
        store.remove(nestedMod);
        require(store.list().size() == 1);

        // A mod installed before this repair is normalised the next time it is listed.
        Path installedByHand = Files.createDirectories(files.resolve("mods/legacy-nested"));
        Files.write(installedByHand.resolve("manifest.txt"), "Name \"Legacy Nested\"\n".getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(installedByHand.resolve("data"));
        Files.write(installedByHand.resolve("data/materials.txt"), nested.getBytes(StandardCharsets.UTF_8));
        NativeModStore.InstalledMod migrated = null;
        for (NativeModStore.InstalledMod mod : new NativeModStore(files).list()) {
            if (mod.name.equals("Legacy Nested")) migrated = mod;
        }
        require(migrated != null);
        String migratedMaterials = read(migrated.directory.resolve("data/materials.txt"));
        require(count(migratedMaterials, "BEGIN Sprite") == 1 && balanced(migratedMaterials));
        try (java.util.stream.Stream<Path> entries = Files.list(migrated.directory.resolve("data"))) {
            require(entries.noneMatch(path -> path.getFileName().toString().startsWith(".patools-write-")));
        }
        store.remove(migrated);
        require(store.list().size() == 1);

        String namedWithComma = store.install(zip("comma/manifest.txt", "comma/data/scripts/Test.lua"));
        require(namedWithComma.equals("警卫, 经典版"));
        require(read(selection).equals("\nLegacy Mod\nAbsent Mod\n警卫, 经典版"));
        NativeModStore reopened = new NativeModStore(files);
        NativeModStore.InstalledMod commaMod = reopened.list().get(1);
        require(commaMod.enabled && commaMod.name.equals(namedWithComma));
        reopened.moveToPriority(commaMod.name, 1);
        require(read(selection).equals("\n警卫, 经典版\nAbsent Mod\nLegacy Mod"));
        reopened.setEnabled(commaMod, false);
        require(read(selection).equals("Absent Mod,Legacy Mod") && !reopened.list().get(1).enabled);
        reopened.remove(commaMod);

        for (String path : Arrays.asList("../escape", "outer/../escape", "/files/escape", "outer/data\\escape")) {
            try (InputStream invalid = zip("outer/manifest.txt", path)) {
                store.install(invalid);
                throw new AssertionError("Unsafe ZIP path was accepted");
            } catch (NativeModStore.InvalidModException expected) {
                require(store.list().size() == 1);
            }
        }
        try {
            store.install(zip("outer/manifest.txt", "outer/Manifest.txt"));
            throw new AssertionError("Conflicting manifest names were accepted");
        } catch (NativeModStore.InvalidModException expected) {
            require(store.list().size() == 1);
        }
        String[] legacyPaths = {"本地模组/manifest.txt", "本地模组/data/scripts/警卫.lua"};
        String[] legacyContents = {"Name \"Legacy ZIP\"\n", "-- test"};
        for (Charset charset : Arrays.asList(Charset.forName("GBK"), StandardCharsets.UTF_8)) {
            String legacyZip = store.install(archive(legacyPaths, legacyContents, charset));
            require(legacyZip.equals("Legacy ZIP"));
            NativeModStore.InstalledMod legacyInstalled = store.list().stream()
                    .filter(mod -> mod.name.equals(legacyZip)).findFirst().get();
            require(read(legacyInstalled.directory.resolve("data/scripts/警卫.lua")).equals("-- test"));
            store.remove(legacyInstalled);
        }

        // A falsely declared UTF-8 name must fail cleanly, even with the
        // legacy-name fallback. Set the flag in both local and central headers.
        byte[] invalidUtf8 = archive(legacyPaths, legacyContents, Charset.forName("GBK")).readAllBytes();
        for (int i = 0; i + 9 < invalidUtf8.length; ++i) {
            if (invalidUtf8[i] != 'P' || invalidUtf8[i + 1] != 'K') continue;
            if (invalidUtf8[i + 2] == 3 && invalidUtf8[i + 3] == 4) invalidUtf8[i + 7] |= 8;
            if (invalidUtf8[i + 2] == 1 && invalidUtf8[i + 3] == 2) invalidUtf8[i + 9] |= 8;
        }
        expectInvalid(store, invalidUtf8, NativeModStore.ModError.CORRUPT_ENTRY);
        expectInvalid(store, new byte[] {'P', 'K', 3, 4}, NativeModStore.ModError.CORRUPT_ENTRY);
        expectInvalid(store, archive(new String[] {"readme.txt"}, new String[] {"not a mod"}).readAllBytes(),
                NativeModStore.ModError.MISSING_MANIFEST);
        expectInvalid(store, archive(new String[] {"manifest.txt"}, new String[] {"Name \"\"\n"}).readAllBytes(),
                NativeModStore.ModError.INVALID_NAME);
        ByteArrayOutputStream nonUtf8Manifest = new ByteArrayOutputStream();
        try (ZipOutputStream output = new ZipOutputStream(nonUtf8Manifest)) {
            output.putNextEntry(new ZipEntry("manifest.txt"));
            output.write("Name \"本地模组\"\n".getBytes(Charset.forName("GBK")));
            output.closeEntry();
        }
        expectInvalid(store, nonUtf8Manifest.toByteArray(), NativeModStore.ModError.TEXT_ENCODING);
        IOException providerFailure = new IOException("Document provider disconnected");
        try {
            store.install(new InputStream() {
                @Override public int read() throws IOException { throw providerFailure; }
            });
            throw new AssertionError("Failed document read was accepted");
        } catch (IOException expected) {
            require(expected == providerFailure);
        }
        // The host JVM has no Android native loader. Both the initial failure
        // and the subsequent failed class initialization must become errors.
        for (int i = 0; i < 2; ++i) {
            expectInvalid(store, new byte[] {'R', 'a', 'r', '!'}, NativeModStore.ModError.ARCHIVE_UNAVAILABLE);
        }
        require(store.list().size() == 1);
        try (java.util.stream.Stream<Path> entries = Files.list(files)) {
            require(entries.noneMatch(path -> path.getFileName().toString().startsWith(".patools-mod-")));
        }
        for (String archive : Arrays.copyOfRange(arguments, 1, arguments.length)) {
            try (InputStream file = Files.newInputStream(Paths.get(archive))) {
                String installedName = store.install(file);
                NativeModStore.InstalledMod installed = store.list().stream()
                        .filter(mod -> mod.name.equals(installedName)).findFirst().get();
                verifyOriginalScripts(Paths.get(archive), installed.directory);
                if (read(installed.directory.resolve("manifest.txt")).contains("F3779067838")
                        && Files.isRegularFile(installed.directory.resolve("data/scripts/EMRguard.lua"))) {
                    String materials = read(installed.directory.resolve("data/materials.txt"));
                    require(count(materials, "Name EliteOps3\n") == 1 && materials.contains("Entity ArmedGuard\n"));
                    require(count(materials, "Name EliteOps4\n") == 1 && materials.contains("Entity DogHandler\n"));
                    require(count(materials, "NumEntities 5\n") == 2 && count(materials, "Vehicle RiotVan\n") == 2);
                    require(!materials.contains("EliteOps2") && !materials.contains("Slogan_I"));
                    store.list();
                    require(materials.equals(read(installed.directory.resolve("data/materials.txt"))));
                    System.out.println("Two mobile reinforcement crews imported once; desktop-only entries skipped.");
                }
                System.out.println("Installed " + installedName + "; original Lua scripts preserved");
            }
        }
        require(store.list().size() == arguments.length);
        for (NativeModStore.InstalledMod mod : store.list()) {
            Path materials = mod.directory.resolve("data/materials.txt");
            if (!Files.isRegularFile(materials)) continue;
            String text = read(materials);
            require(balanced(text));
            if (text.contains("slogan_I")) {
                // The 2010s Chinese Style mod repeats BEGIN Sprite; the engine
                // drops every later object until the run is collapsed.
                require(count(text, "BEGIN Sprite") == 1);
                require(count(text, "BEGIN Object") == 3);
                require(text.contains("ArmedGuard") && text.contains("Guard"));
            }
        }
        System.out.println("ZIP roots, UTF-8/GBK names, corrupt archives, invalid manifests, failed reads, "
                + "unavailable native reader, staging cleanup, "
                + "selection migration, load order, update recovery, removal and traversal rejection verified.");
    }

    private static void verifyWorkshopApproval(Path files) throws IOException {
        NativeModStore store = new NativeModStore(files);
        WorkshopRequirements evidence = new WorkshopRequirements("123", Arrays.asList("Going Green"),
                Arrays.asList(new RequiredWorkshopMod("456", "Fixes & Qol")), true);
        String[] paths = {"manifest.txt"};
        String[] contents = {"Name \"Workshop Test\"\n"};
        try (NativeModStore.PreparedImport pending = store.prepare(archive(paths, contents), null, evidence)) {
            require(pending.getDlcWarning().getWorkshop().equals(evidence.getDlc()));
            require(pending.getRequirements().equals(evidence));
            require(store.list().isEmpty());
        }
        require(countStagedImports(files) == 0);
        NativeModStore.PreparedImport approved = store.prepare(archive(paths, contents), null, evidence);
        store.commit(approved, false);
        NativeModStore.InstalledMod installed = new NativeModStore(files).list().get(0);
        require(installed.getRequirements().equals(evidence));
        require(installed.dlcWarning.getWorkshop().equals(evidence.getDlc()));
        store.setEnabled(installed, false);
        require(new NativeModStore(files).list().get(0).getRequirements().equals(evidence));
        // A later local replacement must not inherit old Workshop evidence.
        try (NativeModStore.PreparedImport local = store.prepare(archive(paths, contents))) {
            store.commit(local, true);
        }
        installed = new NativeModStore(files).list().get(0);
        require(installed.getRequirements() == null && installed.dlcWarning == null);
        System.out.println("Workshop requirements verified through review, cancel, install, reload and replacement.");
    }

    private static void verifyDlcApproval(Path files) throws IOException {
        Path orphan = Files.createDirectory(files.resolve(".patools-mod-old"));
        Files.write(orphan.resolve("content"), new byte[] { 1 });
        String[] paths = {"wrapper/manifest.txt", "wrapper/data/prefabs_dlc.txt"};
        String plain = "Name \"DLC Test\"\n", declared = plain + "RequiredDLC \"Going Green\"\n";
        NativeModStore store = new NativeModStore(files);
        Path selection = files.resolve("patools-active-mods.txt");

        try (NativeModStore.PreparedImport cancel = store.prepare(archive(paths, new String[]{declared, ""}))) {
            require(cancel.getName().equals("DLC Test") && !cancel.getReplacesExisting());
            require(cancel.getDlcWarning() != null && !cancel.getDlcWarning().getDeclared().isEmpty());
            require(new NativeModStore(files).list().isEmpty() && !Files.exists(selection));
            require(!Files.exists(orphan) && countStagedImports(files) == 1);
        }
        require(countStagedImports(files) == 0 && !Files.exists(files.resolve("mods")));

        // A DLC warning survives a cold list and remains visible for disabled mods.
        NativeModStore.PreparedImport first = store.prepare(archive(paths, new String[]{declared, ""}));
        require(store.commit(first, false).equals(first.getName()));
        NativeModStore.InstalledMod installed = new NativeModStore(files).list().get(0);
        require(first.getDlcWarning().equals(installed.dlcWarning));
        store.setEnabled(installed, false);
        require(store.list().get(0).dlcWarning.equals(installed.dlcWarning));
        String[] unsupported = {"wrapper/manifest.txt", "wrapper/data/materials_dlc.txt"};
        ModDlcWarning incoming;
        try (NativeModStore.PreparedImport replacement = store.prepare(archive(unsupported, new String[]{plain, "data"}))) {
            incoming = replacement.getDlcWarning();
            require(replacement.getReplacesExisting() && incoming != null && incoming.getDeclared().isEmpty()
                    && !incoming.getSignals().isEmpty());
            require(store.list().get(0).dlcWarning.equals(first.getDlcWarning()));
        }
        require(store.list().get(0).dlcWarning.equals(first.getDlcWarning()) && countStagedImports(files) == 0);
        store.update(archive(unsupported, new String[]{plain, "data"}), installed.name);
        require(incoming.equals(store.list().get(0).dlcWarning) && !store.list().get(0).enabled);
        try (NativeModStore.PreparedImport prefab = store.prepare(archive(paths, new String[]{plain, ""}))) {
            ModDlcWarning warning = prefab.getDlcWarning();
            require(warning != null && warning.getDeclared().isEmpty()
                    && warning.getSignals().equals(java.util.Collections.singletonList("data/prefabs_dlc.txt")));
            store.commit(prefab, true);
            require(warning.equals(store.list().get(0).dlcWarning));
        }

        NativeModStore.PreparedImport superseded = store.prepare(archive(paths, new String[]{declared, ""}));
        store.update(archive(unsupported, new String[]{plain, "data"}), installed.name);
        try {
            store.commit(superseded, true);
            throw new AssertionError("An intervening update was overwritten");
        } catch (NativeModStore.InvalidModException expected) {
            require(expected.reason == NativeModStore.ModError.CHANGED_UPDATE);
            require(incoming.equals(store.list().get(0).dlcWarning));
        }

        // A previous confirmation cannot resurrect another install that was removed.
        NativeModStore.PreparedImport stale = store.prepare(archive(paths, new String[]{declared, ""}));
        store.remove(installed);
        try {
            store.commit(stale, true);
            throw new AssertionError("Missing replacement target was installed");
        } catch (NativeModStore.InvalidModException expected) {
            require(expected.reason == NativeModStore.ModError.MISSING_UPDATE);
        }
        require(countStagedImports(files) == 0 && store.list().isEmpty());
        NativeModStore.PreparedImport pending = store.prepare(archive(paths, new String[]{declared, ""}));
        store.install(archive(new String[]{"wrapper/manifest.txt"}, new String[]{plain}));
        try {
            store.commit(pending, false);
            throw new AssertionError("Newly installed duplicate was overwritten");
        } catch (NativeModStore.DuplicateModException expected) {
            require(store.list().get(0).dlcWarning == null && countStagedImports(files) == 0);
        }
    }

    private static long countStagedImports(Path files) throws IOException {
        try (java.util.stream.Stream<Path> entries = Files.list(files)) {
            return entries.filter(path -> path.getFileName().toString().startsWith(".patools-mod-")).count();
        }
    }

    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static void verifyOriginalScripts(Path source, Path installed) throws IOException {
        java.util.Map<String, Path> scripts = new java.util.HashMap<>();
        try (java.util.stream.Stream<Path> entries = Files.walk(installed)) {
            for (Path path : (Iterable<Path>) entries::iterator) {
                if (!Files.isRegularFile(path)) continue;
                String relative = installed.relativize(path).toString().replace('\\', '/')
                        .toLowerCase(java.util.Locale.ROOT);
                if (relative.endsWith(".lua")) scripts.put(relative, path);
            }
        }
        try (java.util.zip.ZipFile archive = new java.util.zip.ZipFile(source.toFile())) {
            java.util.Enumeration<? extends ZipEntry> entries = archive.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String[] parts = entry.getName().split("/");
                int data = 0;
                while (data < parts.length && !parts[data].equalsIgnoreCase("data")) ++data;
                if (data == parts.length || !entry.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".lua")) continue;
                String relative = String.join("/", Arrays.copyOfRange(parts, data, parts.length))
                        .toLowerCase(java.util.Locale.ROOT);
                require(scripts.containsKey(relative));
                try (InputStream input = archive.getInputStream(entry)) {
                    require(Arrays.equals(input.readAllBytes(), Files.readAllBytes(scripts.get(relative))));
                }
            }
        }
    }

    private static ByteArrayInputStream zip(String... entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream archive = new ZipOutputStream(bytes)) {
            for (String entry : entries) {
                archive.putNextEntry(new ZipEntry(entry));
                String text = entry.equals("outer/Manifest.txt") ? "\uFEFFName \"Test Mod\"\n"
                        : entry.equals("outer/Data/Language/Manifest.txt")
                        ? "\uFEFFName \"Test Translation\"\nThumbnailSprite german\n"
                        : entry.equals("comma/manifest.txt") ? "Name \"警卫, 经典版\"\n"
                        : entry.equals("outer/manifest.txt") ? "Name \"Test Mod\"\n" : "data";
                archive.write(text.getBytes(StandardCharsets.UTF_8));
                archive.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    private static ByteArrayInputStream archive(String[] names, String[] contents) throws IOException {
        return archive(names, contents, StandardCharsets.UTF_8);
    }

    private static ByteArrayInputStream archive(String[] names, String[] contents, Charset charset) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream archive = new ZipOutputStream(bytes, charset)) {
            for (int i = 0; i < names.length; ++i) {
                archive.putNextEntry(new ZipEntry(names[i]));
                archive.write(contents[i].getBytes(StandardCharsets.UTF_8));
                archive.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    private static void expectInvalid(NativeModStore store, byte[] contents, NativeModStore.ModError reason)
            throws IOException {
        try {
            store.install(new ByteArrayInputStream(contents));
            throw new AssertionError("Invalid archive was installed");
        } catch (NativeModStore.InvalidModException expected) {
            require(expected.reason == reason);
        }
    }

    private static int count(String text, String token) {
        int total = 0;
        for (int index = text.indexOf(token); index >= 0; index = text.indexOf(token, index + token.length())) ++total;
        return total;
    }

    private static boolean balanced(String text) {
        int depth = 0;
        for (String token : text.trim().split("\\s+")) {
            if (token.equals("BEGIN")) {
                ++depth;
            } else if (token.equals("END") && --depth < 0) {
                return false;
            }
        }
        return depth == 0;
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Unexpected mod store state");
    }
}
