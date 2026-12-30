package com.maxjubayeryt.modbundle;

import androidx.appcompat.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.os.Environment;
import android.Manifest;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.widget.CompoundButtonCompat;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.annotation.NonNull;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.maxjubayeryt.modbundle.api.ModrinthApi;
import com.maxjubayeryt.modbundle.api.CurseForgeApi;
import com.maxjubayeryt.modbundle.model.ModResult;
import com.maxjubayeryt.modbundle.model.ModVersion;
import com.maxjubayeryt.modbundle.model.SearchResponse;
import com.maxjubayeryt.modbundle.ui.InstalledModsAdapter;
import com.maxjubayeryt.modbundle.ui.ModAdapter;
import com.maxjubayeryt.modbundle.ui.InstanceAdapter;
import com.maxjubayeryt.modbundle.ui.VersionAdapter;
import com.maxjubayeryt.modbundle.ui.WorldAdapter;
import com.maxjubayeryt.modbundle.ui.ScreenshotAdapter;
import com.maxjubayeryt.modbundle.utils.AnimationManager;
import com.maxjubayeryt.modbundle.utils.ThemeManager;
import com.maxjubayeryt.modbundle.utils.ThemeColors;
import com.maxjubayeryt.modbundle.utils.TaskTracker;
import com.maxjubayeryt.modbundle.utils.WorldFileUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import android.view.LayoutInflater;
import java.util.ArrayList;
import com.maxjubayeryt.modbundle.utils.ModDownloader;
import com.maxjubayeryt.modbundle.utils.PrefManager;
import com.maxjubayeryt.modbundle.ModDetailActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import java.util.Arrays;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_FOLDER = 3001;
    private static final int REQUEST_LOGO = 3002;
    private static final int REQUEST_IMPORT = 3003;

    // Views
    private View layoutBrowse, layoutInstalled, layoutSettings, layoutInstances;
    private EditText searchInput;
    private ImageButton btnFilter;
    private RecyclerView browseRecycler, installedRecycler;
    private TextView emptyBrowse, emptyInstalled, tvFolderPath;
    private View installedLoading;
    private ProgressBar browseProgress;
    private Button btnChooseFolder;

    // State
    private final List<ModResult> modResults = new ArrayList<>();
    private final List<Object> installedMods = new ArrayList<>();
    private ModAdapter modAdapter;
    private InstalledModsAdapter installedAdapter;

    private final ModrinthApi api = new ModrinthApi();
    private final CurseForgeApi curseForgeApi = new CurseForgeApi();
    private boolean hasMoreResults = true;
    private boolean useCurseForge = false;
    private String currentProjectType = "mod";
    // Replaced the old always-visible Modrinth/CurseForge + Mods/ResPacks/Shaders toggle
    // buttons and version/loader spinners with a single filter dialog (see
    // showFilterDialog()) — these two fields are now the source of truth for the
    // currently selected game version/loader instead of a live Spinner selection.
    private String currentGameVersion = "";
    private String currentLoader = "";
    private TextView installedTabMods, installedTabShaders, installedTabResourcepacks, installedTabWorlds, installedTabScreenshots, tvInstalledCount;
    private Button btnImportContent, btnDatapacksBack;
    private RecyclerView worldsRecycler, screenshotsRecycler;
    private TextView emptyWorlds, emptyScreenshots;
    private WorldAdapter worldAdapter;
    private ScreenshotAdapter screenshotAdapter;
    private String currentWorld;
    private String currentTab = "browse";
    private String importRequestType;
    private String quickDatapackWorld;
    // Two-pane landscape detail preview (null in portrait, where detail opens full-screen)
    private View paneDetail;
    private ImageView paneDetailIcon;
    private TextView paneDetailTitle, paneDetailMeta, paneDetailDesc;
    private Button paneDetailPrimary, paneDetailSecondary;
    private Runnable panePrimaryAction, paneSecondaryAction;
    private View taskPill;
    private TextView taskPillLabel, taskPillCount;
    private String updateCheckToken;
    private String currentInstalledType = "mods";
    private android.widget.Button btnCheckUpdates;
    private android.widget.Button btnUpdateAll;
    private boolean includeSnapshots = false;
    private RecyclerView instancesRecycler;
    private String pendingLogoInstancePath;
    
    private InstanceAdapter instanceAdapter;
    private final java.util.List<InstanceAdapter.InstanceEntry> instanceList = new ArrayList<>();
    private ModDownloader downloader;
    private com.maxjubayeryt.modbundle.utils.InstanceNameStore instanceNameStore;
    private com.maxjubayeryt.modbundle.utils.InstalledIndex installedIndex;
    private PrefManager prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TaskTracker.Listener taskPillListener = () -> handler.post(this::updateTaskPill);
    // Bounded pool for installed-list I/O and update checks — used instead of raw
    // `new Thread()` per call so opening the Installed tab, disabling a mod, and
    // "Check Updates" don't spawn dozens of threads at once (the thread-creation
    // overhead itself was a big chunk of the multi-second lag after those actions).
    private static final java.util.concurrent.ExecutorService sBgExecutor =
            java.util.concurrent.Executors.newFixedThreadPool(3);

    // Directory listing gets its own executor. It used to share sBgExecutor with the hash/
    // network work (backfill, update checks), so a refresh after toggling a mod could sit
    // in the queue behind dozens of file hashes before it even started listing.
    private static final java.util.concurrent.ExecutorService sListExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    private int currentOffset = 0;
    private String currentQuery = "";
    private boolean isLoading = false;

    private static final String[] LOADERS = {
        "Any", "fabric", "forge", "neoforge", "quilt"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.maxjubayeryt.modbundle.utils.ThemeManager.apply(this);
        setContentView(R.layout.activity_main);

        prefs = new PrefManager(this);
        downloader = new ModDownloader(this);
        instanceNameStore = new com.maxjubayeryt.modbundle.utils.InstanceNameStore(this);
        installedIndex = new com.maxjubayeryt.modbundle.utils.InstalledIndex(this);
        requestStoragePermissionIfNeeded();
        initViews();
        setupBottomNav();
        setupBrowseRecycler();
        setupFilters();
        setupSearch();
        btnFilter.setOnClickListener(v -> showFilterDialog());
        setupInstalledRecycler();
        setupSettings();
        requestManageStoragePermission();
        setupInstances();

        showTab("browse");

        // Prompt to set folder if not set
        if (!prefs.hasModsFolder()) {
            showFolderPickerPrompt();
        } else {
            updateFolderLabel();
        }
    }

    private void requestStoragePermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                }, 100);
        }
    }

    private void initViews() {
        layoutBrowse    = findViewById(R.id.layout_browse);
        layoutInstalled = findViewById(R.id.layout_installed);
        layoutSettings  = findViewById(R.id.layout_settings);
        layoutInstances = findViewById(R.id.layout_instances);
        searchInput     = findViewById(R.id.search_input);
        btnFilter       = findViewById(R.id.btn_filter);
        browseRecycler  = findViewById(R.id.browse_recycler);
        installedRecycler = findViewById(R.id.installed_recycler);
        emptyBrowse     = findViewById(R.id.empty_browse);
        emptyInstalled  = findViewById(R.id.empty_installed);
        installedLoading = findViewById(R.id.installed_loading);
        tvFolderPath    = findViewById(R.id.tv_folder_path);
        browseProgress  = findViewById(R.id.browse_progress);
        btnChooseFolder = findViewById(R.id.btn_choose_folder);
        installedTabMods = findViewById(R.id.installed_tab_mods);
        installedTabShaders = findViewById(R.id.installed_tab_shaders);
        installedTabResourcepacks = findViewById(R.id.installed_tab_resourcepacks);
        tvInstalledCount = findViewById(R.id.tv_installed_count);
        btnCheckUpdates = findViewById(R.id.btn_check_updates);
        btnUpdateAll = findViewById(R.id.btn_update_all);
        installedTabWorlds = findViewById(R.id.installed_tab_worlds);
        installedTabScreenshots = findViewById(R.id.installed_tab_screenshots);
        btnImportContent = findViewById(R.id.btn_import_content);
        btnDatapacksBack = findViewById(R.id.btn_datapacks_back);
        worldsRecycler = findViewById(R.id.worlds_recycler);
        screenshotsRecycler = findViewById(R.id.screenshots_recycler);
        emptyWorlds = findViewById(R.id.empty_worlds);
        emptyScreenshots = findViewById(R.id.empty_screenshots);
        taskPill = findViewById(R.id.task_pill);
        if (taskPill != null) {
            taskPillLabel = taskPill.findViewById(R.id.task_pill_label);
            taskPillCount = taskPill.findViewById(R.id.task_pill_count);
            TaskTracker.addListener(taskPillListener);
            taskPill.setOnClickListener(v -> showTasksDialog());
            updateTaskPill();
        }
        paneDetail = findViewById(R.id.pane_detail);
        if (paneDetail != null) {
            paneDetailIcon = paneDetail.findViewById(R.id.pane_detail_icon);
            paneDetailTitle = paneDetail.findViewById(R.id.pane_detail_title);
            paneDetailMeta = paneDetail.findViewById(R.id.pane_detail_meta);
            paneDetailDesc = paneDetail.findViewById(R.id.pane_detail_desc);
            paneDetailPrimary = paneDetail.findViewById(R.id.pane_detail_primary);
            paneDetailSecondary = paneDetail.findViewById(R.id.pane_detail_secondary);
            if (paneDetailPrimary != null) paneDetailPrimary.setOnClickListener(v -> { if (panePrimaryAction != null) panePrimaryAction.run(); });
            if (paneDetailSecondary != null) paneDetailSecondary.setOnClickListener(v -> { if (paneSecondaryAction != null) paneSecondaryAction.run(); });
        }
    }

    private boolean isTwoPane() { return paneDetail != null; }

    private void setupBottomNav() {
        BottomNavigationView nav = findViewById(R.id.bottom_nav);
        nav.setOnItemSelectedListener(item -> { showTabForNavId(item.getItemId()); return true; });
        // Tapping the already-selected item doesn't fire the listener above, so without
        // this a desynced tab (see syncTabToNav) could never be recovered by tapping it.
        nav.setOnItemReselectedListener(item -> showTabForNavId(item.getItemId()));
    }

    private void showTabForNavId(int id) {
        if (id == R.id.nav_installed) { showTab("installed"); refreshInstalled(); }
        else if (id == R.id.nav_instances) showTab("instances");
        else if (id == R.id.nav_settings) showTab("settings");
        else showTab("browse");
    }

    /**
     * BottomNavigationView saves and restores its own selected item across recreate()
     * (theme switching, rotation) — but that restoration happens in onRestoreInstanceState,
     * which never fires the selection listener, so the tab *content* stayed on whatever
     * layoutBrowse's default XML visibility was while the nav bar showed a different tab as
     * selected. That's what left Settings unreachable without a full app restart after
     * changing the theme in it.
     *
     * This has to run from onPostCreate rather than onCreate: onRestoreInstanceState runs
     * between the two, so syncing during onCreate reads the pre-restoration selection and
     * gets silently overwritten moments later.
     */
    private void syncTabToNav() {
        BottomNavigationView nav = findViewById(R.id.bottom_nav);
        if (nav != null) showTabForNavId(nav.getSelectedItemId());
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        syncTabToNav();
    }

    private void showTab(String tab) {
        currentTab = tab;
        boolean browse = "browse".equals(tab);
        boolean installed = "installed".equals(tab);
        layoutBrowse.setVisibility(browse ? View.VISIBLE : View.GONE);
        layoutInstalled.setVisibility(installed ? View.VISIBLE : View.GONE);
        layoutSettings.setVisibility("settings".equals(tab) ? View.VISIBLE : View.GONE);
        if (layoutInstances != null) layoutInstances.setVisibility("instances".equals(tab) ? View.VISIBLE : View.GONE);
        for (View v : new View[]{layoutBrowse, layoutInstalled, layoutSettings, layoutInstances}) {
            if (v != null) { v.animate().cancel(); v.setAlpha(1f); v.setTranslationY(0f); v.setTranslationX(0f); }
        }
        if (browse) AnimationManager.fadeIn(layoutBrowse);
        if (installed) AnimationManager.fadeIn(layoutInstalled);
        if (isTwoPane()) {
            paneDetail.setVisibility((browse || installed) ? View.VISIBLE : View.GONE);
            if (browse) {
                if (modResults != null && !modResults.isEmpty()) showBrowsePreview(modResults.get(0));
                else showDetailPlaceholder();
            } else if (installed) {
                showManagePreview();
            }
        }
    }

    private void showDetailPlaceholder() {
        showDetailPreview(null, null, "Nothing selected", currentProjectType,
                "Pick a result on the left to preview it here. Use the install button on a row, or Open details for versions and more.",
                null, null, null, null);
        if (paneDetailPrimary != null) paneDetailPrimary.setVisibility(View.GONE);
        if (paneDetailSecondary != null) paneDetailSecondary.setVisibility(View.GONE);
    }

    private void setupFilters() {
        // An active instance's own saved loader/version (set via "Edit Instance") takes
        // priority over the generic last-used Browse filter for the *initial* selection.
        // This only ever reads from the instance — the filter dialog changing these
        // afterward never writes back into Instance Manager, that only happens through
        // the Edit Instance dialog itself (instanceNameStore.setLoader/setVersion), so
        // switching filters while browsing can't clobber what's saved for the instance.
        String instancePath = getActiveInstancePath();
        String instanceLoader = instancePath != null ? instanceNameStore.getLoader(instancePath) : "";
        String instanceVer = instancePath != null ? instanceNameStore.getVersion(instancePath) : "";
        currentLoader = !instanceLoader.isEmpty() ? instanceLoader : prefs.getLoader();
        currentGameVersion = !instanceVer.isEmpty() ? instanceVer : prefs.getGameVersion();
        if (prefs.hasModsFolder()) {
            searchMods(true);
        }
    }



    private void requestManageStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            }
        }
    }

    private void setupInstances() {
        instanceAdapter = new InstanceAdapter(this, instanceList, (instanceEntry, name) -> {
            android.net.Uri uri;
            String path = instanceEntry.path;
            if (path.startsWith("content://")) {
                uri = android.net.Uri.parse(path);
            } else {
                uri = android.net.Uri.fromFile(new java.io.File(path));
            }
            prefs.saveInstanceUri(uri);
            updateFolderLabel();
            updateActiveInstanceLabel();
            instanceAdapter.setActiveInstancePath(path);
            applyInstanceFilters(path);
            refreshInstallIndexBinding();
            Toast.makeText(this, "Active: " + name, Toast.LENGTH_SHORT).show();
            // Stay on instances tab
        });

        // Wire rename/edit listener - name + loader + version
        instanceAdapter.setRenameListener((instance, currentName) ->
            showInstanceDetailsDialog(instance.path, currentName, false, null, null));

        // Wire logo picker listener
        instanceAdapter.setLogoListener((instance, path) -> {
            String[] logoNames = {"ic_fabric", "ic_quilt", "ic_forge", "ic_neoforge", "gallery"};
            String[] labels = {"Fabric", "Quilt", "Forge", "NeoForge", "Gallery"};

            ArrayAdapter<String> logoAdapter = new ArrayAdapter<>(this, android.R.layout.select_dialog_item, labels);

            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Choose Logo")
                .setAdapter(logoAdapter, (d, which) -> {
                    if (logoNames[which].equals("gallery")) {
                        pendingLogoInstancePath = instance.path;
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("image/*");
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                        startActivityForResult(intent, REQUEST_LOGO);
                    } else {
                        instanceNameStore.setLogo(path, logoNames[which]);
                        instanceAdapter.notifyDataSetChanged();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
        });

        instanceAdapter.setDeleteListener((instance, path) -> {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Remove instance")
                .setMessage("Remove this instance from the app? This will not delete the actual folder.")
                .setPositiveButton("Remove", (d, w) -> {
                    if (instance != null) {
                        instanceList.remove(instance);
                        if (path.equals(prefs.getInstanceUri() != null ? ("file".equals(prefs.getInstanceUri().getScheme()) ? prefs.getInstanceUri().getPath() : prefs.getInstanceUri().toString()) : "")) {
                            prefs.saveInstanceUri(null);
                            updateFolderLabel();
                            updateActiveInstanceLabel();
                        }
                        instanceAdapter.notifyDataSetChanged();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
        });

        android.view.View instLayout = layoutInstances;
        if (instLayout != null) {
            instancesRecycler = instLayout.findViewById(R.id.instances_recycler);
            ImageButton btnAddInstance = instLayout.findViewById(R.id.btn_add_instance);

            if (instancesRecycler != null) {
                instancesRecycler.setLayoutManager(new LinearLayoutManager(this));
                instancesRecycler.setHasFixedSize(true);
                instancesRecycler.setNestedScrollingEnabled(false);
                instancesRecycler.setItemAnimator(AnimationManager.expressiveItemAnimator());
                instancesRecycler.setAdapter(instanceAdapter);
            }
            if (btnAddInstance != null) btnAddInstance.setOnClickListener(v -> openFolderPicker());
        }

        // Set active path on adapter and restore saved instance to the list
        android.net.Uri activeUri = prefs.getInstanceUri();
        if (activeUri != null) {
            addInstanceFromUri(activeUri);
            Uri preferred = resolvePreferredInstanceUri(activeUri);
            if (preferred != null) {
                String activePath = "file".equals(preferred.getScheme()) ? preferred.getPath() : activeUri.toString();
                instanceAdapter.setActiveInstancePath(activePath);
            }
        }
        updateActiveInstanceLabel();
    }

    /**
     * Name / loader / Minecraft version editor for an instance. In forced mode (used right after
     * a folder is picked to add a new instance) there is no "Any" choice, the dialog can't be
     * dismissed by tapping outside or pressing back, and Save is rejected until a loader and a
     * Minecraft version are selected. Cancel discards the instance entirely via onCancelled.
     */
    private void showInstanceDetailsDialog(String path, String currentName, boolean forced,
                                           Runnable onSaved, Runnable onCancelled) {
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(48, 16, 48, 8);

        android.widget.EditText etName = new android.widget.EditText(this);
        etName.setHint("Instance name");
        etName.setText(currentName);
        etName.setTextColor(com.maxjubayeryt.modbundle.utils.ThemeColors.onSurface(etName));
        etName.setHintTextColor(com.maxjubayeryt.modbundle.utils.ThemeColors.onSurfaceVariant(etName));
        layout.addView(etName);

        android.widget.TextView tvLoader = new android.widget.TextView(this);
        tvLoader.setText(forced ? "Loader (required)" : "Loader");
        tvLoader.setTextColor(com.maxjubayeryt.modbundle.utils.ThemeColors.onSurfaceVariant(tvLoader));
        tvLoader.setTextSize(12f);
        tvLoader.setPadding(0, 20, 0, 4);
        layout.addView(tvLoader);
        final String[] loaderChoices = forced ? Arrays.copyOfRange(LOADERS, 1, LOADERS.length) : LOADERS;
        android.widget.Spinner spLoader = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> lAd = new android.widget.ArrayAdapter<>(
            this, android.R.layout.simple_spinner_item, loaderChoices);
        lAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spLoader.setAdapter(lAd);
        String savedL = instanceNameStore.getLoader(path);
        for (int i = 0; i < loaderChoices.length; i++) {
            if (loaderChoices[i].equalsIgnoreCase(savedL)) { spLoader.setSelection(i); break; }
        }
        layout.addView(spLoader);

        android.widget.TextView tvVer = new android.widget.TextView(this);
        tvVer.setText(forced ? "Minecraft Version (required)" : "Minecraft Version");
        tvVer.setTextColor(com.maxjubayeryt.modbundle.utils.ThemeColors.onSurfaceVariant(tvVer));
        tvVer.setTextSize(12f);
        tvVer.setPadding(0, 20, 0, 4);
        layout.addView(tvVer);

        android.widget.CheckBox cbSnap = new android.widget.CheckBox(this);
        cbSnap.setText("Include Snapshots");
        cbSnap.setTextColor(com.maxjubayeryt.modbundle.utils.ThemeColors.onSurfaceVariant(cbSnap));
        CompoundButtonCompat.setButtonTintList(cbSnap, android.content.res.ColorStateList.valueOf(com.maxjubayeryt.modbundle.utils.ThemeColors.primary(cbSnap)));
        cbSnap.setChecked(false);
        layout.addView(cbSnap);

        android.widget.Spinner spVersion = new android.widget.Spinner(this);
        layout.addView(spVersion);

        final boolean[] snapState = {false};
        final boolean[] firstLoad = {true};
        final boolean[] versionsLoaded = {false};
        java.util.List<String> verList = new java.util.ArrayList<>();
        if (!forced) verList.add("Any");
        android.widget.ArrayAdapter<String> verAd = new android.widget.ArrayAdapter<>(
            this, android.R.layout.simple_spinner_item, verList);
        verAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spVersion.setAdapter(verAd);

        final Runnable[] loadVersions = {null};
        loadVersions[0] = () -> {
            api.getGameVersions(snapState[0], versions -> {
                handler.post(() -> {
                    Object sel = spVersion.getSelectedItem();
                    String target = firstLoad[0] ? instanceNameStore.getVersion(path) : (sel != null ? sel.toString() : "");
                    firstLoad[0] = false;
                    verList.clear();
                    if (!forced) verList.add("Any");
                    verList.addAll(versions.subList(Math.min(1, versions.size()), versions.size()));
                    verAd.notifyDataSetChanged();
                    versionsLoaded[0] = !verList.isEmpty();
                    for (int i = 0; i < verList.size(); i++) {
                        if (verList.get(i).equals(target)) { spVersion.setSelection(i); break; }
                    }
                });
            }, err -> {
                if (forced) handler.post(() -> Toast.makeText(this,
                        "Couldn't load Minecraft versions. Check your connection and toggle Include Snapshots to retry.",
                        Toast.LENGTH_LONG).show());
            });
        };
        loadVersions[0].run();

        cbSnap.setOnCheckedChangeListener((btn, isChecked) -> {
            snapState[0] = isChecked;
            loadVersions[0].run();
        });

        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(forced ? "New Instance" : "Edit Instance")
                .setView(layout)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null);
        if (forced) builder.setCancelable(false);
        final androidx.appcompat.app.AlertDialog dialog = builder.create();
        dialog.setOnShowListener(di -> {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                Object selL = spLoader.getSelectedItem();
                Object selV = spVersion.getSelectedItem();
                String newLoader = selL != null ? selL.toString() : "";
                String newVersion = selV != null ? selV.toString() : "";
                if (forced && (newLoader.isEmpty() || newVersion.isEmpty() || !versionsLoaded[0])) {
                    Toast.makeText(this, "Select a loader and a Minecraft version to add this instance", Toast.LENGTH_SHORT).show();
                    return;
                }
                String newName = etName.getText().toString().trim();
                if ("Any".equals(newLoader)) newLoader = "";
                if ("Any".equals(newVersion)) newVersion = "";
                if (!newName.isEmpty()) instanceNameStore.setName(path, newName);
                instanceNameStore.setLoader(path, newLoader);
                instanceNameStore.setVersion(path, newVersion);
                instanceAdapter.notifyDataSetChanged();
                updateActiveInstanceLabel();
                dialog.dismiss();
                if (onSaved != null) onSaved.run();
            });
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
                dialog.dismiss();
                if (onCancelled != null) onCancelled.run();
            });
        });
        dialog.show();
    }

    /**
     * Entry point for a freshly picked instance folder. The instance is NOT added (nor made
     * active) until the user has chosen a loader and Minecraft version in the forced dialog;
     * cancelling it leaves the app exactly as it was. Folders that are already known, or that
     * already have both values stored, skip the dialog.
     */
    private void requestInstanceSetup(Uri saveUri, String path, boolean contentUri, Uri treeUri) {
        boolean known = false;
        for (InstanceAdapter.InstanceEntry e : instanceList) if (e.path.equals(path)) { known = true; break; }
        String l = instanceNameStore.getLoader(path), v = instanceNameStore.getVersion(path);
        boolean configured = l != null && !l.isEmpty() && v != null && !v.isEmpty();
        if (known || configured) {
            commitNewInstance(saveUri, path, contentUri, treeUri);
            return;
        }
        showInstanceDetailsDialog(path, "", true,
            () -> commitNewInstance(saveUri, path, contentUri, treeUri), null);
    }

    private void commitNewInstance(Uri saveUri, String path, boolean contentUri, Uri treeUri) {
        prefs.saveInstanceUri(saveUri);
        addInstanceIfNotPresent(new InstanceAdapter.InstanceEntry(path, contentUri));
        instanceAdapter.setActiveInstancePath(path);
        updateFolderLabel();
        updateActiveInstanceLabel();
        refreshInstallIndexBinding();
        applyInstanceFilters(path); // runs the search itself when loader/version are set
        if (!(instanceNameStore.getLoader(path).length() > 0 || instanceNameStore.getVersion(path).length() > 0)) searchMods(true);
        // Use the instance's own icon.webp as its logo, if it has one and no logo was chosen yet.
        if (instanceNameStore.getLogo(path) == null) {
            sBgExecutor.execute(() -> {
                String logo = importInstanceIcon(path, treeUri);
                if (logo != null) handler.post(() -> {
                    if (instanceNameStore.getLogo(path) == null) {
                        instanceNameStore.setLogo(path, logo);
                        instanceAdapter.notifyDataSetChanged();
                    }
                });
            });
        }
    }

    /**
     * Looks for icon.webp in the instance folder (plain path first, then via the SAF tree) and
     * copies it into app-private storage so the logo keeps working regardless of storage
     * permissions. Returns a file:// URI string for InstanceNameStore, or null if none exists.
     */
    private String importInstanceIcon(String path, Uri treeUri) {
        java.io.File dest = null;
        try {
            java.io.File dir = new java.io.File(getFilesDir(), "instance_icons");
            if (!dir.exists()) dir.mkdirs();
            dest = new java.io.File(dir, Integer.toHexString(path.hashCode()) + "_" + Long.toHexString(System.nanoTime()) + ".webp");
            java.io.InputStream in = null;
            if (!path.startsWith("content://")) {
                java.io.File icon = new java.io.File(path, "icon.webp");
                if (icon.isFile() && icon.canRead()) in = new java.io.FileInputStream(icon);
            }
            if (in == null && treeUri != null && "content".equals(treeUri.getScheme())) {
                androidx.documentfile.provider.DocumentFile root = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, treeUri);
                androidx.documentfile.provider.DocumentFile icon = root != null ? root.findFile("icon.webp") : null;
                if (icon != null && icon.isFile()) in = getContentResolver().openInputStream(icon.getUri());
            }
            if (in == null) return null;
            try (java.io.InputStream src = in; java.io.OutputStream out = new java.io.FileOutputStream(dest)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = src.read(buf)) != -1) out.write(buf, 0, n);
            }
            if (android.graphics.BitmapFactory.decodeFile(dest.getAbsolutePath()) == null) { dest.delete(); return null; }
            return Uri.fromFile(dest).toString();
        } catch (Exception e) {
            if (dest != null) dest.delete();
            return null;
        }
    }

    private void addInstanceIfNotPresent(InstanceAdapter.InstanceEntry instanceEntry) {
        if (instanceEntry == null) return;
        String path = instanceEntry.path;
        boolean isContentUri = path.startsWith("content://");
        if (!isContentUri) {
            java.io.File instanceDir = new java.io.File(path);
            if (!instanceDir.exists() || !instanceDir.isDirectory()) return;
        }
        for (InstanceAdapter.InstanceEntry entry : instanceList) {
            if (entry.path.equals(path)) return;
        }
        instanceList.add(instanceEntry);
        instanceAdapter.notifyDataSetChanged();
    }

    private Uri resolvePreferredInstanceUri(Uri uri) {
        if (uri == null) return null;
        if ("file".equals(uri.getScheme())) return uri;
        if ("content".equals(uri.getScheme())) {
            String realPath = getRealPathFromUri(uri);
            if (realPath != null) {
                java.io.File instanceDir = new java.io.File(realPath);
                if (instanceDir.exists() && instanceDir.isDirectory()) {
                    return Uri.fromFile(instanceDir);
                }
            }
        }
        return uri;
    }

    /**
     * Resolves the currently-active instance's storage path, the same way
     * setupInstances() does for the instance list's "active" highlight — pulled out
     * here so Browse's initial filter setup can use it too, without depending on
     * setupInstances() having already populated the instance list UI.
     */
    /** Points the browse adapter at the install index for whichever instance is active. */
    private void refreshInstallIndexBinding() {
        if (installedAdapter != null) installedAdapter.setInstalledIndex(installedIndex, getActiveInstancePath());
        if (modAdapter == null) return;
        modAdapter.setInstalledIndex(installedIndex, getActiveInstancePath());
        modAdapter.setInstallStateResolver((mod, callback) -> {
            String instanceKey = getActiveInstancePath();
            String installedFile = installedIndex.getInstalledFileName(instanceKey, mod.projectId);
            if (installedFile == null) { callback.accept(ModAdapter.RowState.INSTALLED); return; }

            String version = getSelectedVersion();
            String loader = "mod".equals(currentProjectType) ? getSelectedLoader() : "";

            if ("curseforge".equals(mod.source)) {
                // getFiles() already returns the full file list newest-first, so the state
                // is just "does the newest file match what's recorded as installed" — no
                // second network call needed like the switch-version dialog's per-file
                // download-url resolution requires.
                curseForgeApi.getFiles(mod.projectId, version, loader, files -> handler.post(() -> {
                    if (files == null || files.isEmpty() || !files.get(0).has("fileName")) {
                        callback.accept(ModAdapter.RowState.INSTALLED); return;
                    }
                    String newestFileName = files.get(0).get("fileName").getAsString();
                    boolean isCurrent = newestFileName == null || newestFileName.equals(installedFile);
                    callback.accept(isCurrent ? ModAdapter.RowState.INSTALLED : ModAdapter.RowState.UPDATE);
                }), err -> handler.post(() -> callback.accept(ModAdapter.RowState.INSTALLED)));
                return;
            }

            api.getVersions(mod.projectId, version, loader, versions -> handler.post(() -> {
                if (versions == null || versions.isEmpty()) { callback.accept(ModAdapter.RowState.INSTALLED); return; }
                ModVersion.VersionFile newest = ModDownloader.getPrimaryFile(versions.get(0));
                boolean isCurrent = newest == null || newest.filename == null
                        || newest.filename.equals(installedFile);
                callback.accept(isCurrent ? ModAdapter.RowState.INSTALLED : ModAdapter.RowState.UPDATE);
            }), err -> handler.post(() -> callback.accept(ModAdapter.RowState.INSTALLED)));
        });
    }

    /**
     * Installs the newest version matching the current filter directly from the browse row,
     * without opening the detail screen first. Shows an inline spinner on that row while it
     * runs, and records the result so the row can immediately read "Installed".
     */
    private void quickInstall(ModResult mod) {
        final String projectId = mod.projectId;
        modAdapter.setInstalling(projectId, true);
        TaskTracker.begin("install-" + projectId, "Installing " + (mod.title != null ? mod.title : "content"));

        String version = getSelectedVersion();
        // Resource packs/shaders aren't loader-specific — same reason searchMods() skips it.
        String loader = "mod".equals(currentProjectType) ? getSelectedLoader() : "";

        if ("curseforge".equals(mod.source)) {
            curseForgeApi.getFiles(projectId, version, loader, files -> handler.post(() -> {
                if (files == null || files.isEmpty()) { failQuickInstall(projectId, "No matching version found"); return; }
                com.google.gson.JsonObject f = files.get(0);
                if (!f.has("id") || !f.has("fileName")) { failQuickInstall(projectId, "No matching version found"); return; }
                String fileId = f.get("id").getAsString();
                String fileName = f.get("fileName").getAsString();
                curseForgeApi.getDownloadUrl(projectId, fileId, url -> handler.post(() -> {
                    if (url == null || url.isEmpty()) {
                        failQuickInstall(projectId, "This file can only be downloaded from CurseForge's site");
                        return;
                    }
                    ModVersion.VersionFile vf = new ModVersion.VersionFile();
                    vf.url = url; vf.filename = fileName; vf.primary = true;
                    runQuickDownload(projectId, vf, fileName, version, loader);
                }), err -> handler.post(() -> failQuickInstall(projectId, "Couldn't resolve download link")));
            }), err -> handler.post(() -> failQuickInstall(projectId, "No matching version found")));
        } else {
            api.getVersions(projectId, version, loader, versions -> handler.post(() -> {
                if (versions == null || versions.isEmpty()) { failQuickInstall(projectId, "No matching version found"); return; }
                ModVersion latest = versions.get(0);
                ModVersion.VersionFile vf = ModDownloader.getPrimaryFile(latest);
                if (vf == null) { failQuickInstall(projectId, "No downloadable file"); return; }
                runQuickDownload(projectId, vf, latest.versionNumber, version, loader);
            }), err -> handler.post(() -> failQuickInstall(projectId, "Couldn't load versions")));
        }
    }

    private void runQuickDownload(String projectId, ModVersion.VersionFile file,
                                  String versionLabel, String gameVersion, String loader) {
        if ("datapack".equals(currentProjectType) && quickDatapackWorld == null) {
            pickWorldForDatapack(() -> runQuickDownload(projectId, file, versionLabel, gameVersion, loader),
                    () -> { quickDatapackWorld = null; if (modAdapter != null) modAdapter.setInstalling(projectId, false); });
            return;
        }
        if ("world".equals(currentProjectType)) {
            runQuickDownloadWorld(projectId, file);
            return;
        }
        String destType = "mod".equals(currentProjectType) ? "mods"
                : "resourcepack".equals(currentProjectType) ? "resourcepacks"
                : "datapack".equals(currentProjectType) ? "saves/" + quickDatapackWorld + "/datapacks"
                : "shaderpacks";
        // If this project is already installed under a different filename, this install is
        // really an update — the superseded file has to be removed once the new one lands,
        // or both versions would sit in the folder at once.
        final String supersededFile = installedIndex.getInstalledFileName(getActiveInstancePath(), projectId);

        ModDownloader.DownloadCallback callback = new ModDownloader.DownloadCallback() {
            public void onProgress(String fileName, int percent) {}
            public void onSuccess(String fileName) {
                handler.post(() -> {
                    modAdapter.setInstalling(projectId, false);
                    TaskTracker.end("install-" + projectId);
                    quickDatapackWorld = null;
                    if (supersededFile != null && !supersededFile.equals(file.filename)) {
                        deleteInstalledFileByName(destType, supersededFile);
                    }
                    installedIndex.record(getActiveInstancePath(), projectId, file.filename, versionLabel);
                    modAdapter.clearStateCache();
                    Toast.makeText(MainActivity.this, "Installed " + file.filename, Toast.LENGTH_SHORT).show();
                });
            }
            public void onError(String error) {
                handler.post(() -> { quickDatapackWorld = null; failQuickInstall(projectId, "Install failed: " + error); });
            }
        };

        Uri instanceUri = prefs.getInstanceUri();
        if (instanceUri != null && "content".equals(instanceUri.getScheme())) {
            downloader.downloadMod(file, instanceUri, destType, null, gameVersion, loader, callback);
        } else {
            java.io.File instanceDir = getLegacyInstanceDir();
            if (instanceDir == null) { failQuickInstall(projectId, "No instance folder set"); return; }
            downloader.downloadMod(file, new java.io.File(instanceDir, destType), null, gameVersion, loader, callback);
        }
    }

    /** Worlds download as a zip, then extract into saves/ (there is no flat install folder). */
    private void runQuickDownloadWorld(String projectId, ModVersion.VersionFile file) {
        final java.io.File gameDir = getLegacyInstanceDir();
        if (gameDir == null) { failQuickInstall(projectId, "Worlds need an instance folder with a file path"); return; }
        ModDownloader.DownloadCallback callback = new ModDownloader.DownloadCallback() {
            public void onProgress(String fileName, int percent) {}
            public void onSuccess(String fileName) {
                sBgExecutor.execute(() -> {
                    java.io.File zip = new java.io.File(getCacheDir(), fileName);
                    String error = null;
                    try {
                        WorldFileUtils.extractWorldZip(zip, WorldFileUtils.savesDir(gameDir), file.filename);
                    } catch (Exception e) {
                        error = e.getMessage() != null ? e.getMessage() : "Extract failed";
                    }
                    zip.delete();
                    final String failText = error;
                    handler.post(() -> {
                        modAdapter.setInstalling(projectId, false);
                        TaskTracker.end("install-" + projectId);
                        if (failText != null) Toast.makeText(MainActivity.this, "World install failed: " + failText, Toast.LENGTH_LONG).show();
                        else Toast.makeText(MainActivity.this, "World installed", Toast.LENGTH_SHORT).show();
                    });
                });
            }
            public void onError(String error) {
                handler.post(() -> failQuickInstall(projectId, "Install failed: " + error));
            }
        };
        downloader.downloadMod(file, getCacheDir(), null, "", "", callback);
    }

    /**
     * Deletes one file by name from a subfolder of the active instance, handling both SAF
     * and legacy-file instances. Used to remove the version a browse-row update replaces.
     */
    private void deleteInstalledFileByName(String subFolder, String fileName) {
        try {
            Uri instanceUri = prefs.getInstanceUri();
            if (instanceUri != null && "content".equals(instanceUri.getScheme())) {
                androidx.documentfile.provider.DocumentFile dir =
                        androidx.documentfile.provider.DocumentFile.fromTreeUri(this, instanceUri);
                if (dir == null) return;
                androidx.documentfile.provider.DocumentFile sub = dir;
                for (String segment : subFolder.split("/")) {
                    if (sub == null) break;
                    sub = sub.findFile(segment);
                }
                if (sub == null) return;
                androidx.documentfile.provider.DocumentFile target = sub.findFile(fileName);
                if (target == null) target = sub.findFile(fileName + ".disabled");
                if (target != null) target.delete();
            } else {
                java.io.File instanceDir = getLegacyInstanceDir();
                if (instanceDir == null) return;
                java.io.File target = new java.io.File(new java.io.File(instanceDir, subFolder), fileName);
                if (!target.exists()) target = new java.io.File(new java.io.File(instanceDir, subFolder), fileName + ".disabled");
                if (target.exists()) target.delete();
            }
        } catch (Exception ignored) { }
    }

    private void failQuickInstall(String projectId, String message) {
        modAdapter.setInstalling(projectId, false);
        TaskTracker.end("install-" + projectId);
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private String getActiveInstancePath() {
        Uri activeUri = prefs.getInstanceUri();
        if (activeUri == null) return null;
        Uri preferred = resolvePreferredInstanceUri(activeUri);
        if (preferred == null) return null;
        return "file".equals(preferred.getScheme()) ? preferred.getPath() : activeUri.toString();
    }

    private void addInstanceFromUri(Uri uri) {
        if (uri == null) return;
        Uri preferred = resolvePreferredInstanceUri(uri);
        if (preferred != null && "file".equals(preferred.getScheme())) {
            addInstanceIfNotPresent(new InstanceAdapter.InstanceEntry(preferred.getPath(), false));
            return;
        }
        if (uri.toString().startsWith("content://")) {
            addInstanceIfNotPresent(new InstanceAdapter.InstanceEntry(uri.toString(), true));
        }
    }

    private void updateActiveInstanceLabel() {
        if (layoutInstances == null) return;
        android.widget.TextView tvActive = layoutInstances.findViewById(R.id.tv_active_instance);
        if (tvActive == null) return;
        android.net.Uri uri = prefs.getInstanceUri();
        if (uri == null) {
            tvActive.setText("No instance selected");
        } else {
            String path = "file".equals(uri.getScheme()) ? uri.getPath() : uri.toString();
            String customName = instanceNameStore.getName(path);
            String display = (customName != null && !customName.isEmpty()) ? customName : getUriDisplayName(uri);
            if (display == null) display = uri.toString();
            tvActive.setText("Active: " + display);
        }
    }



    private void setupSearch() {
        searchInput.addTextChangedListener(new TextWatcher() {
            private final Handler h = new Handler(Looper.getMainLooper());
            private Runnable pending;
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                if (pending != null) h.removeCallbacks(pending);
                pending = () -> searchMods(true);
                h.postDelayed(pending, 500);
            }
            public void afterTextChanged(Editable s) {}
        });
    }

    private void setupBrowseRecycler() {
        modAdapter = new ModAdapter(this, modResults, new com.maxjubayeryt.modbundle.ui.ModAdapter.OnInstallClickListener() {
            public void onInstallClick(com.maxjubayeryt.modbundle.model.ModResult mod) {
                if (!prefs.hasInstanceFolder()) { showFolderPickerPrompt(); return; }
                quickInstall(mod);
            }
            public void onModClick(com.maxjubayeryt.modbundle.model.ModResult mod) {
                if (!prefs.hasInstanceFolder()) { showFolderPickerPrompt(); return; }
                if (isTwoPane()) { showBrowsePreview(mod); return; }
                openDetail(mod);
            }
        });
        browseRecycler.setLayoutManager(new LinearLayoutManager(this));
        browseRecycler.setHasFixedSize(true);
        browseRecycler.setNestedScrollingEnabled(false);
        browseRecycler.setAdapter(modAdapter);
        browseRecycler.setItemAnimator(AnimationManager.expressiveItemAnimator());
        refreshInstallIndexBinding();
        browseRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (dy <= 0 || isLoading || !hasMoreResults) return;
                LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (layoutManager == null) return;
                int totalItemCount = layoutManager.getItemCount();
                int lastVisibleItem = layoutManager.findLastVisibleItemPosition();
                if (lastVisibleItem >= totalItemCount - 2) {
                    searchMods(false);
                }
            }
        });
    }

    /** Copy+delete fallback when a SAF provider won't rename a document in place. */
    private void renameSafInstalled(Object mod, androidx.documentfile.provider.DocumentFile df, String oldName, String newName) {
        sBgExecutor.execute(() -> {
            boolean ok = false;
            try {
                Uri instanceUri = prefs.getInstanceUri();
                androidx.documentfile.provider.DocumentFile dir = instanceUri != null
                        ? androidx.documentfile.provider.DocumentFile.fromTreeUri(this, instanceUri) : null;
                String folder = "datapacks".equals(currentInstalledType) && currentWorld != null
                        ? "saves/" + currentWorld + "/datapacks" : currentInstalledType;
                if (dir != null) {
                    for (String segment : folder.split("/")) {
                        androidx.documentfile.provider.DocumentFile next = dir.findFile(segment);
                        if (next == null) break;
                        dir = next;
                    }
                }
                androidx.documentfile.provider.DocumentFile created = dir != null ? dir.createFile("application/octet-stream", newName) : null;
                if (created != null) {
                    try (java.io.InputStream in = getContentResolver().openInputStream(df.getUri());
                         java.io.OutputStream out = getContentResolver().openOutputStream(created.getUri())) {
                        if (in != null && out != null) {
                            WorldFileUtils.copy(in, out);
                            ok = true;
                        }
                    }
                    if (ok) df.delete();
                }
            } catch (Exception ignored) {}
            final boolean success = ok;
            handler.post(() -> {
                if (success) {
                    com.maxjubayeryt.modbundle.utils.ContentNameResolver.invalidate(oldName);
                    refreshInstalled();
                } else {
                    Toast.makeText(MainActivity.this, "Couldn't rename this file on this storage", Toast.LENGTH_LONG).show();
                    refreshInstalled(); // rebinds the switch back to the real state
                }
            });
        });
    }

    /** World folder names of the active instance (file path or SAF), for the datapack picker. */
    private java.util.List<String> listWorldNames() {
        java.util.List<String> names = new ArrayList<>();
        java.io.File gameDir = getLegacyInstanceDir();
        if (gameDir != null) {
            for (java.io.File w : WorldFileUtils.listWorlds(gameDir)) names.add(w.getName());
            return names;
        }
        try {
            Uri instanceUri = prefs.getInstanceUri();
            androidx.documentfile.provider.DocumentFile saves = null;
            if (instanceUri != null && "content".equals(instanceUri.getScheme())) {
                androidx.documentfile.provider.DocumentFile root = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, instanceUri);
                saves = root != null ? root.findFile("saves") : null;
            }
            if (saves != null) {
                for (androidx.documentfile.provider.DocumentFile d : saves.listFiles()) {
                    if (d.isDirectory() && d.findFile("level.dat") != null && d.getName() != null) names.add(d.getName());
                }
            }
        } catch (Exception ignored) {}
        return names;
    }

    private void pickWorldForDatapack(Runnable onPicked, Runnable onCancelled) {
        java.util.List<String> worlds = listWorldNames();
        if (worlds.isEmpty()) {
            Toast.makeText(this, "No worlds found — create or import a world first", Toast.LENGTH_LONG).show();
            onCancelled.run();
            return;
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Install datapack into which world?")
                .setItems(worlds.toArray(new String[0]), (d, w) -> {
                    quickDatapackWorld = worlds.get(w);
                    onPicked.run();
                })
                .setNegativeButton("Cancel", (d, w) -> onCancelled.run())
                .show();
    }

    private void openDetail(com.maxjubayeryt.modbundle.model.ModResult mod) {
        String modJson = new com.google.gson.Gson().toJson(mod);
        Intent intent = new Intent(MainActivity.this, ModDetailActivity.class);
        intent.putExtra(ModDetailActivity.EXTRA_MOD, modJson);
        intent.putExtra(ModDetailActivity.EXTRA_PROJECT_TYPE, currentProjectType);
        intent.putExtra(ModDetailActivity.EXTRA_SOURCE, mod.source);
        intent.putExtra("game_version", getSelectedVersion());
        intent.putExtra("loader", getSelectedLoader());
        intent.putExtra("include_snapshots", includeSnapshots);
        startActivity(intent);
        AnimationManager.overridePending(this);
    }

    /** Generic two-pane preview writer: icon is a remote URL, a File, or null (placeholder). */
    private void showDetailPreview(Object icon, Integer iconRes, String title, String meta, String desc,
                                   String primaryLabel, Runnable primaryAction,
                                   String secondaryLabel, Runnable secondaryAction) {
        if (!isTwoPane()) return;
        if (paneDetailIcon != null) {
            paneDetailIcon.setImageResource(R.drawable.ic_mod_default);
            if (icon instanceof String && !((String) icon).isEmpty()) {
                com.bumptech.glide.Glide.with(paneDetailIcon.getContext()).load((String) icon)
                        .centerCrop().placeholder(R.drawable.bg_icon_placeholder).into(paneDetailIcon);
            } else if (icon instanceof java.io.File) {
                com.bumptech.glide.Glide.with(paneDetailIcon.getContext()).load((java.io.File) icon)
                        .centerCrop().placeholder(R.drawable.bg_icon_placeholder).into(paneDetailIcon);
            } else if (iconRes != null) {
                paneDetailIcon.setImageResource(iconRes);
            }
            AnimationManager.enter(paneDetailIcon);
        }
        if (paneDetailTitle != null) paneDetailTitle.setText(title != null ? title : "");
        if (paneDetailMeta != null) paneDetailMeta.setText(meta != null ? meta : "");
        if (paneDetailDesc != null) paneDetailDesc.setText(desc != null ? desc : "");
        panePrimaryAction = primaryAction;
        paneSecondaryAction = secondaryAction;
        if (paneDetailPrimary != null) {
            paneDetailPrimary.setText(primaryLabel != null ? primaryLabel : "Open");
            paneDetailPrimary.setVisibility(primaryAction != null ? View.VISIBLE : View.GONE);
        }
        if (paneDetailSecondary != null) {
            paneDetailSecondary.setText(secondaryLabel != null ? secondaryLabel : "Import");
            paneDetailSecondary.setVisibility(secondaryAction != null ? View.VISIBLE : View.GONE);
        }
        AnimationManager.enter(paneDetailTitle);
    }

    private void showBrowsePreview(com.maxjubayeryt.modbundle.model.ModResult mod) {
        if (mod == null) { showDetailPlaceholder(); return; }
        String meta = String.format(java.util.Locale.US, "%s · %d downloads · %s",
                currentProjectType, mod.downloads, mod.source != null ? mod.source : "");
        showDetailPreview(mod.iconUrl, null, mod.title, meta, mod.description,
                "Open details", () -> openDetail(mod),
                "Install", () -> { if (prefs.hasInstanceFolder()) quickInstall(mod); else showFolderPickerPrompt(); });
    }

    private String installedTypeLabel(String type) {
        if ("shaderpacks".equals(type)) return "Shader packs";
        if ("resourcepacks".equals(type)) return "Resource packs";
        if ("worlds".equals(type)) return "Worlds";
        if ("screenshots".equals(type)) return "Screenshots";
        if ("datapacks".equals(type)) return "Datapacks" + (currentWorld != null ? " — " + currentWorld : "");
        return "Mods";
    }

    private void showManagePreview() {
        if (!isTwoPane()) return;
        String title = installedTypeLabel(currentInstalledType);
        String meta = tvFolderPath != null && tvFolderPath.getText() != null ? tvFolderPath.getText().toString() : "";
        String desc;
        String secondary = "Import file";
        Runnable secondaryAction = this::launchImport;
        if ("worlds".equals(currentInstalledType)) desc = "Worlds live in saves/. Open one to manage its datapacks, export it as a zip, or import a world zip.";
        else if ("screenshots".equals(currentInstalledType)) { desc = "Screenshots from this instance. Tap one to view, share or delete it."; secondary = null; secondaryAction = null; }
        else if ("datapacks".equals(currentInstalledType)) desc = "Datapacks for this world. Toggle, delete or import .zip datapacks here.";
        else desc = "Installed " + title.toLowerCase(java.util.Locale.US) + ". Toggle, update, switch version or delete from the list; import a file with the button below.";
        showDetailPreview(null, "worlds".equals(currentInstalledType) ? R.drawable.ic_world
                        : "screenshots".equals(currentInstalledType) ? R.drawable.ic_screenshot : R.drawable.ic_installed,
                title, meta, desc, null, null, secondary, secondaryAction);
    }

    private void setupInstalledRecycler() {
        installedTabMods.setOnClickListener(v -> { currentInstalledType = "mods"; currentWorld = null; switchInstalledTab(); refreshInstalled(); });
        installedTabShaders.setOnClickListener(v -> { currentInstalledType = "shaderpacks"; currentWorld = null; switchInstalledTab(); refreshInstalled(); });
        installedTabResourcepacks.setOnClickListener(v -> { currentInstalledType = "resourcepacks"; currentWorld = null; switchInstalledTab(); refreshInstalled(); });
        if (installedTabWorlds != null) installedTabWorlds.setOnClickListener(v -> { currentInstalledType = "worlds"; currentWorld = null; switchInstalledTab(); refreshInstalled(); });
        if (installedTabScreenshots != null) installedTabScreenshots.setOnClickListener(v -> { currentInstalledType = "screenshots"; currentWorld = null; switchInstalledTab(); refreshInstalled(); });
        if (btnDatapacksBack != null) btnDatapacksBack.setOnClickListener(v -> { currentInstalledType = "worlds"; currentWorld = null; switchInstalledTab(); refreshInstalled(); });
        if (btnImportContent != null) btnImportContent.setOnClickListener(v -> launchImport());
        ensureWorldAndScreenshotAdapters();

        installedAdapter = new InstalledModsAdapter(installedMods,
            mod -> {
                String modName = (mod instanceof androidx.documentfile.provider.DocumentFile)
                    ? ((androidx.documentfile.provider.DocumentFile) mod).getName()
                    : ((java.io.File) mod).getName();
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Delete?")
                    .setMessage("Remove \"" + modName + "\"?")
                    .setPositiveButton("Delete", (d, w) -> {
                        boolean deleted = (mod instanceof androidx.documentfile.provider.DocumentFile)
                            ? ((androidx.documentfile.provider.DocumentFile) mod).delete()
                            : ((java.io.File) mod).delete();
                        if (deleted) {
                            // Drop its install-index entry too, otherwise browse would keep
                            // showing "Installed" for a project whose file is now gone.
                            installedIndex.forgetByFileName(getActiveInstancePath(), modName);
                            refreshInstalled();
                            if (modAdapter != null) modAdapter.clearStateCache();
                            Toast.makeText(this, "Removed", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Cancel", null).show();
            },
            mod -> {
                // Was gated to mods only — the switch is now shown for every content type,
                // so the actual toggle action has to work for all of them too, or tapping
                // it on a resource pack/shader would silently do nothing.
                if (mod instanceof androidx.documentfile.provider.DocumentFile) {
                    androidx.documentfile.provider.DocumentFile df = (androidx.documentfile.provider.DocumentFile) mod;
                    String name = df.getName(); if (name == null) return;
                    String newName = name.endsWith(".disabled") ? name.replace(".disabled", "") : name + ".disabled";
                    boolean renamed = false;
                    try {
                        renamed = df.renameTo(newName);
                    } catch (RuntimeException ignored) { // includes UnsupportedOperationException
                        renamed = false; // SingleDocumentFile cannot rename in place
                    }
                    if (renamed) {
                        com.maxjubayeryt.modbundle.utils.ContentNameResolver.invalidate(name);
                        refreshSingleInstalledItem(mod, mod);
                    } else {
                        // Fallback for providers that refuse rename: copy to the new name
                        // in the same folder, then delete the original (background thread).
                        renameSafInstalled(mod, df, name, newName);
                    }
                } else if (mod instanceof java.io.File) {
                    java.io.File f = (java.io.File) mod;
                    String name = f.getName();
                    // Unlike DocumentFile, java.io.File is an immutable path wrapper —
                    // renameTo() performs the OS rename but leaves this object reporting the
                    // OLD name. The list has to hold the new File reference or a targeted
                    // notifyItemChanged() would rebind the row with stale data instead of
                    // fixing the "whole list flashes" problem.
                    java.io.File renamed = new java.io.File(f.getParent(),
                            name.endsWith(".disabled") ? name.replace(".disabled", "") : name + ".disabled");
                    if (f.renameTo(renamed)) {
                        com.maxjubayeryt.modbundle.utils.ContentNameResolver.invalidate(name);
                        refreshSingleInstalledItem(mod, renamed);
                    }
                }
            },
            (mod, meta) -> performUpdate(mod, meta)
        );
        installedAdapter.setOnSwitchVersionListener(this::showSwitchVersionDialog);
        installedAdapter.setInstalledIndex(installedIndex, getActiveInstancePath());

        btnCheckUpdates.setOnClickListener(v -> checkUpdates());
        btnUpdateAll.setOnClickListener(v -> {
            boolean startedAny = false;
            for (Object mod : new java.util.ArrayList<>(installedMods)) {
                String fileName = (mod instanceof androidx.documentfile.provider.DocumentFile)
                        ? ((androidx.documentfile.provider.DocumentFile) mod).getName() : ((java.io.File) mod).getName();
                com.maxjubayeryt.modbundle.utils.ModMetadata meta = fileName != null ? installedAdapter.getMetaCache().get(fileName) : null;
                if (meta != null && meta.hasUpdate) { performUpdate(mod, meta); startedAny = true; }
            }
            if (!startedAny) refreshUpdateAllVisibility();
        });

        installedRecycler.setLayoutManager(new LinearLayoutManager(this));
        installedRecycler.setHasFixedSize(true);
        installedRecycler.setNestedScrollingEnabled(false);
        installedRecycler.setAdapter(installedAdapter);
        installedRecycler.setItemAnimator(AnimationManager.expressiveItemAnimator());
    }

    private void switchInstalledTab() {
        paintInstalledTab(installedTabMods, "mods");
        paintInstalledTab(installedTabShaders, "shaderpacks");
        paintInstalledTab(installedTabResourcepacks, "resourcepacks");
        paintInstalledTab(installedTabWorlds, "worlds");
        paintInstalledTab(installedTabScreenshots, "screenshots");
        boolean listType = "mods".equals(currentInstalledType) || "shaderpacks".equals(currentInstalledType)
                || "resourcepacks".equals(currentInstalledType) || "datapacks".equals(currentInstalledType);
        if (installedAdapter != null) {
            installedAdapter.setShowDisable(true);
            installedAdapter.setCurrentType("datapacks".equals(currentInstalledType) ? "mods" : currentInstalledType);
            installedAdapter.notifyDataSetChanged();
        }
        if (btnCheckUpdates != null) btnCheckUpdates.setVisibility(listType && !"datapacks".equals(currentInstalledType) ? View.VISIBLE : View.GONE);
        if (btnUpdateAll != null && !listType) btnUpdateAll.setVisibility(View.GONE);
        if (btnImportContent != null) {
            btnImportContent.setVisibility("screenshots".equals(currentInstalledType) ? View.GONE : View.VISIBLE);
            btnImportContent.setText("worlds".equals(currentInstalledType) ? "Import world" : "Import");
        }
        if (btnDatapacksBack != null) btnDatapacksBack.setVisibility("datapacks".equals(currentInstalledType) ? View.VISIBLE : View.GONE);
        if (installedRecycler != null) installedRecycler.scrollToPosition(0);
        if (worldsRecycler != null) worldsRecycler.scrollToPosition(0);
        if (screenshotsRecycler != null) screenshotsRecycler.scrollToPosition(0);
        if ("installed".equals(currentTab)) showManagePreview();
    }

    private void paintInstalledTab(TextView tab, String type) {
        if (tab == null) return;
        boolean selected = type.equals(currentInstalledType);
        tab.setTextColor(selected ? ThemeColors.primary(tab) : ThemeColors.onSurfaceVariant(tab));
        tab.setTypeface(null, selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        AnimationManager.springPress(tab);
    }

    private void setupSettings() {
        btnChooseFolder.setOnClickListener(v -> openFolderPicker());
        updateFolderLabel();

        Spinner spTheme = findViewById(R.id.spinner_theme);
        if (spTheme != null) {
            String[] themeOptions = {"System Default", "Light", "Dark"};
            ArrayAdapter<String> themeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, themeOptions);
            themeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spTheme.setAdapter(themeAdapter);
            spTheme.setSelection(prefs.getThemeMode());
            spTheme.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                public void onItemSelected(AdapterView<?> a, View v, int position, long id) {
                    // setAdapter() fires an implicit selection for position 0, and the
                    // setSelection() call above can fire a second one for the saved value —
                    // both happen during setup, before any real user interaction. A "first
                    // event is a phantom" flag only ever swallows ONE of those, so when the
                    // saved mode isn't 0 (Dark, the app's default, is 2) the second spurious
                    // event was read as a genuine change and called recreate() — which reruns
                    // this exact setup on the new Activity, firing the same spurious event
                    // again. That infinite loop is what caused the flickering and the
                    // inability to leave Settings after switching themes. Comparing against
                    // the actual saved value instead is robust regardless of how many setup
                    // events fire, since none of them differ from what's already saved.
                    if (position == prefs.getThemeMode()) return;
                    prefs.saveThemeMode(position);
                    // Recreating applies the new night mode immediately without losing the
                    // current tab/instance/search state (onCreate re-reads all of that).
                    com.maxjubayeryt.modbundle.ModBundleApp.applyThemeMode(position);
                    recreate();
                }
                public void onNothingSelected(AdapterView<?> a) {}
            });
        }

        // Color source: Material You, ModBundle default, a generated preset
        // scheme, or a custom color with lightness/darkness variants (ThemeManager).
        Spinner spColorPreset = findViewById(R.id.spinner_color_preset);
        Button btnCustomColor = findViewById(R.id.btn_custom_color);
        SeekBar seekLightness = findViewById(R.id.seek_theme_lightness);
        SeekBar seekDarkness = findViewById(R.id.seek_theme_darkness);
        View tvLightness = findViewById(R.id.tv_theme_lightness);
        View tvDarkness = findViewById(R.id.tv_theme_darkness);
        Runnable updateCustomVisibility = () -> {
            boolean custom = ThemeManager.SOURCE_CUSTOM.equals(prefs.getColorSource());
            if (btnCustomColor != null) btnCustomColor.setVisibility(custom ? View.VISIBLE : View.GONE);
            if (seekLightness != null) seekLightness.setVisibility(custom ? View.VISIBLE : View.GONE);
            if (seekDarkness != null) seekDarkness.setVisibility(custom ? View.VISIBLE : View.GONE);
            if (tvLightness != null) tvLightness.setVisibility(custom ? View.VISIBLE : View.GONE);
            if (tvDarkness != null) tvDarkness.setVisibility(custom ? View.VISIBLE : View.GONE);
        };
        if (spColorPreset != null) {
            ArrayAdapter<String> presetAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, ThemeManager.sourceLabels());
            presetAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spColorPreset.setAdapter(presetAdapter);
            spColorPreset.setSelection(ThemeManager.indexForSource(prefs.getColorSource()));
            spColorPreset.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                public void onItemSelected(AdapterView<?> a, View v, int position, long id) {
                    String source = ThemeManager.sourceForIndex(position);
                    if (source.equals(prefs.getColorSource())) { updateCustomVisibility.run(); return; }
                    prefs.saveColorSource(source);
                    recreate();
                }
                public void onNothingSelected(AdapterView<?> a) {}
            });
        }
        updateCustomVisibility.run();
        if (btnCustomColor != null) btnCustomColor.setOnClickListener(v -> showCustomColorDialog());
        if (seekLightness != null) {
            seekLightness.setProgress(prefs.getCustomLightness() + 2);
            seekLightness.setOnSeekBarChangeListener(themeSeekListener(true));
        }
        if (seekDarkness != null) {
            seekDarkness.setProgress(prefs.getCustomDarkness());
            seekDarkness.setOnSeekBarChangeListener(themeSeekListener(false));
        }

        int[] linkIds = {
            R.id.tv_link_youtube, R.id.tv_github_link, R.id.tv_link_kofi,
            R.id.tv_link_patreon, R.id.tv_discord_link,
            R.id.tv_link_copper_github, R.id.tv_link_modrinth
        };
        for (int id : linkIds) {
            android.view.View lv = findViewById(id);
            if (lv != null) {
                lv.setOnClickListener(view -> {
                    Object tag = view.getTag();
                    if (tag != null) {
                        startActivity(new android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(tag.toString())));
                    }
                });
            }
        }
    }

    private void searchMods(boolean reset) {
        if (isLoading) return;
        if (!reset && !hasMoreResults) return;
        if (reset) {
            currentOffset = 0;
            modResults.clear();
            modAdapter.notifyDataSetChanged();
            hasMoreResults = true;
        }

        final String searchToken = TaskTracker.newToken("search");
        TaskTracker.begin(searchToken, "Searching…");
        isLoading = true;
        browseProgress.setVisibility(View.VISIBLE);
        emptyBrowse.setVisibility(View.GONE);

        currentQuery = searchInput.getText().toString().trim();
        String version = getSelectedVersion();
        // Resource packs and shader packs have no mod-loader tag on Modrinth/CurseForge —
        // their versions aren't Fabric/Forge/etc-specific — so passing the loader filter
        // for them returns zero results instead of "no filter applied". Only mods use it.
        String loader  = "mod".equals(currentProjectType) ? getSelectedLoader() : "";

        if (useCurseForge) {
            curseForgeApi.searchMods(currentQuery, version, loader, currentOffset, currentProjectType, results -> {
                runOnUiThread(() -> {
                    browseProgress.setVisibility(android.view.View.GONE);
                    TaskTracker.end(searchToken);
                    isLoading = false;
                    if (reset) { modAdapter.getMods().clear(); modAdapter.notifyDataSetChanged(); }
                    if (results.isEmpty()) {
                        hasMoreResults = false;
                        if (modAdapter.getItemCount() == 0) emptyBrowse.setVisibility(android.view.View.VISIBLE);
                    } else {
                        emptyBrowse.setVisibility(android.view.View.GONE);
                        modAdapter.getMods().addAll(results); modAdapter.notifyDataSetChanged();
                        if (reset && isTwoPane() && !results.isEmpty()) showBrowsePreview(results.get(0));
                        currentOffset += results.size();
                    }
                });
            }, error -> runOnUiThread(() -> {
                browseProgress.setVisibility(android.view.View.GONE);
                TaskTracker.end(searchToken);
                isLoading = false;
                Toast.makeText(this, "CurseForge error: " + error, Toast.LENGTH_SHORT).show();
            }));
            return;
        }
        api.searchMods(currentQuery, version, loader, currentOffset, currentProjectType, new ModrinthApi.Callback<SearchResponse>() {
            public void onSuccess(SearchResponse result) {
                handler.post(() -> {
                    isLoading = false;
                    TaskTracker.end(searchToken);
                    browseProgress.setVisibility(View.GONE);
                    if (result.hits != null) {
                        for (ModResult mod : result.hits) {
                            mod.isInstalled = false;
                        }
                        modResults.addAll(result.hits);
                        modAdapter.notifyDataSetChanged();
                        if (reset && isTwoPane() && !modResults.isEmpty()) showBrowsePreview(modResults.get(0));
                        currentOffset += result.hits.size();
                        hasMoreResults = currentOffset < result.totalHits;
                    } else {
                        hasMoreResults = false;
                    }
                    emptyBrowse.setVisibility(modResults.isEmpty() ? View.VISIBLE : View.GONE);
                });
            }
            public void onError(String error) {
                handler.post(() -> {
                    isLoading = false;
                    TaskTracker.end(searchToken);
                    browseProgress.setVisibility(View.GONE);
                    Toast.makeText(MainActivity.this, "Error: " + error, Toast.LENGTH_SHORT).show();
                    emptyBrowse.setVisibility(modResults.isEmpty() ? View.VISIBLE : View.GONE);
                });
            }
        });
    }

    private void showInstallDialog(ModResult mod) {
        String version = getSelectedVersion();
        String loader  = getSelectedLoader();
        com.maxjubayeryt.modbundle.ui.M3ProgressDialog loading = new com.maxjubayeryt.modbundle.ui.M3ProgressDialog(this);
        loading.setMessage("Fetching versions…");
        loading.show();

        if ("curseforge".equals(mod.source)) {
            curseForgeApi.getLatestFile(mod.projectId, version, loader, fileObj -> {
                handler.post(() -> {
                    loading.dismiss();
                    if (fileObj == null || !fileObj.has("id") || !fileObj.has("fileName")) {
                        Toast.makeText(this, "No versions found", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String fileId = fileObj.get("id").getAsString();
                    String fileName = fileObj.get("fileName").getAsString();
                    if (fileId == null || fileId.isEmpty() || fileName == null || fileName.isEmpty()) {
                        Toast.makeText(this, "No versions found", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    curseForgeApi.getDownloadUrl(mod.projectId, fileId, url -> {
                        handler.post(() -> {
                            if (url == null || url.isEmpty()) {
                                Toast.makeText(this, "Unable to download file", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                                .setTitle("Install: " + mod.title)
                                .setMessage(fileName)
                                .setPositiveButton("Install", (d, w) -> {
                                    ModVersion.VersionFile file = new ModVersion.VersionFile();
                                    file.url = url;
                                    file.filename = fileName;
                                    ModVersion fakeVersion = new ModVersion();
                                    fakeVersion.versionNumber = fileName;
                                    fakeVersion.dependencies = new java.util.ArrayList<>();
                                    showDependencySelectionDialog(mod, fakeVersion, file);
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                        });
                    }, error2 -> handler.post(() ->
                        Toast.makeText(this, "CF Error: " + error2, Toast.LENGTH_SHORT).show()
                    ));
                });
            }, error -> handler.post(() -> {
                loading.dismiss();
                Toast.makeText(this, "CF Error: " + error, Toast.LENGTH_SHORT).show();
            }));
            return;
        }
        api.getVersions(mod.projectId, version, loader, versions -> {
            handler.post(() -> {
                loading.dismiss();
                if (versions == null || versions.isEmpty()) {
                    Toast.makeText(this, "No compatible versions found.", Toast.LENGTH_LONG).show();
                    return;
                }
                String[] labels = new String[versions.size()];
                for (int i = 0; i < versions.size(); i++) {
                    ModVersion v = versions.get(i);
                    labels[i] = v.versionNumber + " (" + String.join(", ", v.gameVersions) + ")";
                }
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Install: " + mod.title)
                    .setItems(labels, (d, which) -> {
                        ModVersion selected = versions.get(which);
                        ModVersion.VersionFile file = ModDownloader.getPrimaryFile(selected);
                        if (file != null) showDependencySelectionDialog(mod, selected, file);
                    })
                    .setNegativeButton("Cancel", null).show();
            });
        }, error -> handler.post(() -> { loading.dismiss(); Toast.makeText(this, "Error: " + error, Toast.LENGTH_SHORT).show(); }));
    }

    private void startDownload(ModResult mod, ModVersion version, ModVersion.VersionFile file) {
        startDownload(mod, version, file, version.dependencies);
    }

    private void startDownload(ModResult mod, ModVersion version, ModVersion.VersionFile file, List<ModVersion.Dependency> dependencies) {
        com.maxjubayeryt.modbundle.ui.M3ProgressDialog progress = new com.maxjubayeryt.modbundle.ui.M3ProgressDialog(this);
        progress.setTitle("Installing " + mod.title);
        progress.setMessage("Downloading…");
        progress.setProgressStyle(com.maxjubayeryt.modbundle.ui.M3ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();

        ModDownloader.DownloadCallback callback = new ModDownloader.DownloadCallback() {
            public void onProgress(String fileName, int percent) {
                handler.post(() -> { progress.setMessage(fileName); progress.setProgress(percent); });
            }
            public void onSuccess(String fileName) {
                handler.post(() -> {
                    progress.dismiss();
                    Toast.makeText(MainActivity.this, mod.title + " installed!", Toast.LENGTH_SHORT).show();
                    mod.isInstalled = true;
                    modAdapter.notifyDataSetChanged();
                });
            }
            public void onError(String error) {
                handler.post(() -> { progress.dismiss(); Toast.makeText(MainActivity.this, "Install failed: " + error, Toast.LENGTH_LONG).show(); });
            }
        };

        String subFolder = "resourcepack".equals(currentProjectType) ? "resourcepacks" : "shader".equals(currentProjectType) ? "shaderpacks" : "mods";
        // Use instance-stored loader/version for dependency downloads
        String depVersion = "", depLoader = "";
        Uri depUri = prefs.getInstanceUri();
        if (depUri != null) {
            String depPath = "file".equals(depUri.getScheme()) ? depUri.getPath() : depUri.toString();
            if (depPath != null) {
                depLoader = instanceNameStore.getLoader(depPath);
                depVersion = instanceNameStore.getVersion(depPath);
            }
        }
        String dependencyGameVersion = depVersion.isEmpty() ? getSelectedVersion() : depVersion;
        String dependencyLoader = depLoader.isEmpty() ? getSelectedLoader() : depLoader;
        // Override with actual mod's version/loader if more specific
        if (version.gameVersions != null && !version.gameVersions.isEmpty() && !version.gameVersions.get(0).isEmpty()) {
            dependencyGameVersion = version.gameVersions.get(0);
        }
        if (version.loaders != null && !version.loaders.isEmpty() && !version.loaders.get(0).isEmpty()) {
            dependencyLoader = version.loaders.get(0);
        }
        Uri instanceUri = prefs.getInstanceUri();
        if (instanceUri != null && "content".equals(instanceUri.getScheme())) {
            downloader.downloadMod(file, instanceUri, subFolder, dependencies, dependencyGameVersion, dependencyLoader, callback);
        } else {
            java.io.File targetDir = getTargetDirLegacy();
            if (targetDir == null) { progress.dismiss(); showFolderPickerPrompt(); return; }
            downloader.downloadMod(file, targetDir, dependencies, dependencyGameVersion, dependencyLoader, callback);
        }
    }

    private void showDependencySelectionDialog(ModResult mod, ModVersion version, ModVersion.VersionFile file) {
        if (version.dependencies == null || version.dependencies.isEmpty()) {
            startDownload(mod, version, file);
            return;
        }

        java.util.List<ModVersion.Dependency> deps = new java.util.ArrayList<>();
        java.util.List<String> labels = new java.util.ArrayList<>();
        java.util.List<Boolean> checked = new java.util.ArrayList<>();
        for (ModVersion.Dependency dep : version.dependencies) {
            if (dep == null || dep.projectId == null) continue;
            deps.add(dep);
            String type = dep.dependencyType != null ? dep.dependencyType : "required";
            labels.add(("required".equals(type) ? "Required: " : "Optional: ") + dep.projectId);
            checked.add("required".equals(type));
        }

        if (deps.isEmpty()) {
            startDownload(mod, version, file);
            return;
        }

        CharSequence[] items = labels.toArray(new CharSequence[0]);
        boolean[] initialChecked = new boolean[checked.size()];
        for (int i = 0; i < checked.size(); i++) initialChecked[i] = checked.get(i);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Install dependencies")
            .setMessage("Select which dependencies to install with this mod.")
            .setMultiChoiceItems(items, initialChecked, (dialog, which, isChecked) -> initialChecked[which] = isChecked)
            .setPositiveButton("Install selected", (d, w) -> {
                List<ModVersion.Dependency> selectedDeps = new ArrayList<>();
                for (int i = 0; i < deps.size(); i++) {
                    if (initialChecked[i]) selectedDeps.add(deps.get(i));
                }
                startDownload(mod, version, file, selectedDeps);
            })
            .setNeutralButton("Install without deps", (d, w) -> startDownload(mod, version, file, new ArrayList<>()))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void checkUpdates() {
        if ("datapacks".equals(currentInstalledType)) {
            Toast.makeText(this, "Datapack updates aren't supported yet", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!"mods".equals(currentInstalledType) && !"shaderpacks".equals(currentInstalledType) && !"resourcepacks".equals(currentInstalledType)) return;
        updateCheckToken = TaskTracker.newToken("updates");
        TaskTracker.begin(updateCheckToken, "Checking for updates…");
        btnCheckUpdates.setEnabled(false);
        btnCheckUpdates.setText("Checking...");
        if (btnUpdateAll != null) btnUpdateAll.setVisibility(View.GONE);
        installedAdapter.getMetaCache().clear();
        installedAdapter.notifyDataSetChanged();

        java.util.List<Object> modsCopy = new java.util.ArrayList<>(installedMods);
        if (modsCopy.isEmpty()) {
            finishCheckUpdates(0);
            return;
        }
        java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger(modsCopy.size());
        java.util.concurrent.atomic.AtomicInteger updatesFound = new java.util.concurrent.atomic.AtomicInteger(0);

        // Instance's stored loader/game-version take priority, falling back to whatever
        // the Browse spinners currently have.
        String iMcVer = "", iLoader = "";
        android.net.Uri iUri = prefs.getInstanceUri();
        if (iUri != null) {
            String ipath = "file".equals(iUri.getScheme()) ? iUri.getPath() : iUri.toString();
            if (ipath != null) { iLoader = instanceNameStore.getLoader(ipath); iMcVer = instanceNameStore.getVersion(ipath); }
        }
        if (iMcVer.isEmpty()) iMcVer = getSelectedVersion();
        if (iLoader.isEmpty()) iLoader = getSelectedLoader();
        // Resource packs and shader packs don't carry mod-loader tags on Modrinth (their
        // versions are loader-less), so filtering their update lookup by e.g. "fabric"
        // silently returns zero matches — which is why updates never showed up for those
        // two content types. Only mods get the loader filter.
        if (!"mods".equals(currentInstalledType)) iLoader = "";
        final String checkVer = iMcVer;
        final String checkLoad = iLoader;

        com.maxjubayeryt.modbundle.utils.ContentUpdateChecker checker = new com.maxjubayeryt.modbundle.utils.ContentUpdateChecker();

        for (Object mod : modsCopy) {
            sBgExecutor.execute(() -> {
                String fileName = (mod instanceof androidx.documentfile.provider.DocumentFile)
                        ? ((androidx.documentfile.provider.DocumentFile) mod).getName() : ((java.io.File) mod).getName();
                if (fileName != null && fileName.endsWith(".disabled")) {
                    if (pending.decrementAndGet() <= 0) finishCheckUpdates(updatesFound.get());
                    return;
                }

                // Hash-based lookup (SHA1 -> Modrinth, murmur2 -> CurseForge fallback) works
                // identically for mods, resource packs, and shader packs — unlike the old
                // ModMetadataParser-only approach, it doesn't depend on the file carrying its
                // own embedded project id, which resource/shader packs never do. This is what
                // makes update checking actually work for those two content types.
                com.maxjubayeryt.modbundle.utils.ContentUpdateChecker.ResultCallback onResult = result -> {
                    if (result != null && result.hasUpdate && fileName != null) {
                        com.maxjubayeryt.modbundle.utils.ModMetadata meta = new com.maxjubayeryt.modbundle.utils.ModMetadata();
                        meta.hasUpdate = true;
                        meta.latestVersion = result.latestVersionName;
                        meta.latestFileUrl = result.latestFileUrl;
                        meta.latestFileName = result.latestFileName;
                        updatesFound.incrementAndGet();
                        handler.post(() -> {
                            installedAdapter.getMetaCache().put(fileName, meta);
                            scheduleMetaCacheRefresh();
                        });
                    }
                    if (pending.decrementAndGet() <= 0) finishCheckUpdates(updatesFound.get());
                };

                try {
                    if (mod instanceof androidx.documentfile.provider.DocumentFile) {
                        checker.check(this, (androidx.documentfile.provider.DocumentFile) mod, checkVer, checkLoad, onResult);
                    } else {
                        checker.check((java.io.File) mod, checkVer, checkLoad, onResult);
                    }
                } catch (Exception e) { if (pending.decrementAndGet() <= 0) finishCheckUpdates(updatesFound.get()); }
            });
        }
    }

    /** Update All stays visible only while an installed file still has a pending update. */
    private void refreshUpdateAllVisibility() {
        if (btnUpdateAll == null || installedAdapter == null) return;
        boolean anyPending = false;
        for (Object mod : installedMods) {
            String fileName = (mod instanceof androidx.documentfile.provider.DocumentFile)
                    ? ((androidx.documentfile.provider.DocumentFile) mod).getName() : mod instanceof java.io.File
                    ? ((java.io.File) mod).getName() : null;
            if (fileName == null) continue;
            com.maxjubayeryt.modbundle.utils.ModMetadata meta = installedAdapter.getMetaCache().get(fileName);
            if (meta != null && meta.hasUpdate) { anyPending = true; break; }
        }
        btnUpdateAll.setVisibility(anyPending ? View.VISIBLE : View.GONE);
    }

    private void finishCheckUpdates(int updatesFound) {
        if (updateCheckToken != null) { TaskTracker.end(updateCheckToken); updateCheckToken = null; }
        handler.post(() -> {
            if (btnCheckUpdates != null) { btnCheckUpdates.setEnabled(true); btnCheckUpdates.setText("Check Updates"); }
            if (btnUpdateAll != null) btnUpdateAll.setVisibility(updatesFound > 0 ? View.VISIBLE : View.GONE);
            if (pendingMetaCacheRefresh != null) { handler.removeCallbacks(pendingMetaCacheRefresh); pendingMetaCacheRefresh = null; }
            installedAdapter.notifyDataSetChanged();
        });
    }

    /**
     * Lets the user switch an already-installed mod, resource pack, or shader pack to a
     * different version — ported from Copper-Android's ModVersionListFragment version
     * picker, generalized here to work for all three content types (Copper only offers
     * it for mods). Resolves the installed file's Modrinth project via
     * {@link com.maxjubayeryt.modbundle.utils.ContentUpdateChecker} (hash-based, so it works even
     * for resource/shader packs that carry no embedded project id), then reuses the same
     * VersionAdapter the browse screen uses to list and pick a version to switch to.
     */
    private void showSwitchVersionDialog(Object mod) {
        if ("datapacks".equals(currentInstalledType)) {
            Toast.makeText(this, "Version switching isn't available for datapacks", Toast.LENGTH_SHORT).show();
            return;
        }
        String fileName = (mod instanceof androidx.documentfile.provider.DocumentFile)
                ? ((androidx.documentfile.provider.DocumentFile) mod).getName()
                : ((java.io.File) mod).getName();

        com.maxjubayeryt.modbundle.ui.M3ProgressDialog resolving = new com.maxjubayeryt.modbundle.ui.M3ProgressDialog(this);
        resolving.setTitle("Looking up " + fileName + "\u2026");
        resolving.setMessage("Identifying content on Modrinth/CurseForge");
        resolving.setCancelable(true);
        resolving.show();

        com.maxjubayeryt.modbundle.utils.ContentUpdateChecker checker = new com.maxjubayeryt.modbundle.utils.ContentUpdateChecker();

        // Reuse the checker's own hash resolution instead of duplicating it: ask it for
        // "updates" against an empty game version/loader filter, which — because it hits
        // Modrinth's version_file-by-hash endpoint first — also gives us the project id
        // via the version list that comes back.
        java.util.function.BiConsumer<String, String> openVersionList = (projectId, source) -> {
            resolving.dismiss();
            if (projectId == null) {
                Toast.makeText(this, "Couldn't identify this file on Modrinth or CurseForge", Toast.LENGTH_LONG).show();
                return;
            }
            // Fetched WITHOUT the game-version/loader filter on purpose: the dialog's
            // "Show incompatible versions" toggle filters client-side, so incompatible
            // versions have to actually be in the list to be revealable. Filtering them
            // out server-side here is what would make that toggle do nothing.
            api.getVersions(projectId, "", "", versions -> handler.post(() -> {
                if (versions == null || versions.isEmpty()) {
                    Toast.makeText(this, "No versions found for this content", Toast.LENGTH_SHORT).show();
                    return;
                }
                View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_version_list, null);
                RecyclerView recycler = dialogView.findViewById(R.id.detail_versions_recycler);
                TextView toggleIncompatible = dialogView.findViewById(R.id.switch_version_toggle_incompatible);
                recycler.setLayoutManager(new LinearLayoutManager(this));
                AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle("Switch version")
                        .setView(dialogView)
                        .setNegativeButton("Cancel", null)
                        .create();
                VersionAdapter adapter = new VersionAdapter(versions, (version, file) -> {
                    dialog.dismiss();
                    switchInstalledContentVersion(mod, fileName, file);
                });
                // Marks which row is the currently installed one, so the buttons read
                // Installed / Update / Downgrade rather than all saying the same thing.
                adapter.setInstalledFileName(fileName);
                adapter.setCompatibilityFilter(getSelectedVersion(),
                        "mods".equals(currentInstalledType) ? getSelectedLoader() : "");
                final boolean[] showIncompatible = {false};
                toggleIncompatible.setOnClickListener(v -> {
                    showIncompatible[0] = !showIncompatible[0];
                    toggleIncompatible.setText(showIncompatible[0]
                            ? "Hide incompatible versions" : "Show incompatible versions");
                    adapter.setShowIncompatible(showIncompatible[0]);
                });
                recycler.setAdapter(adapter);
                dialog.show();
            }), error -> handler.post(() ->
                    Toast.makeText(this, "Failed to load versions: " + error, Toast.LENGTH_SHORT).show()));
        };

        if (mod instanceof androidx.documentfile.provider.DocumentFile) {
            checker.check(this, (androidx.documentfile.provider.DocumentFile) mod, "", "", result ->
                    resolveProjectIdThen((androidx.documentfile.provider.DocumentFile) mod, null, openVersionList));
        } else {
            checker.check((java.io.File) mod, "", "", result ->
                    resolveProjectIdThen(null, (java.io.File) mod, openVersionList));
        }
    }

    /**
     * ContentUpdateChecker.Result deliberately doesn't expose the resolved project id
     * (it's only meant for update/icon lookups), so for "switch version" we re-hash the
     * file here and query Modrinth's version_file endpoint directly to get it — the same
     * lookup ContentUpdateChecker does internally, kept in one place there and reused
     * here to avoid growing that class's public surface just for this dialog.
     */
    private void resolveProjectIdThen(androidx.documentfile.provider.DocumentFile safFile, java.io.File plainFile,
                                       java.util.function.BiConsumer<String, String> callback) {
        new Thread(() -> {
            try {
                java.io.InputStream is = safFile != null
                        ? getContentResolver().openInputStream(safFile.getUri())
                        : new java.io.FileInputStream(plainFile);
                if (is == null) { handler.post(() -> callback.accept(null, null)); return; }
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int read;
                while ((read = is.read(buf)) != -1) bos.write(buf, 0, read);
                is.close();
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
                byte[] digest = md.digest(bos.toByteArray());
                StringBuilder sb = new StringBuilder();
                for (byte b : digest) sb.append(String.format("%02x", b));

                api.getVersionFromHash(sb.toString(),
                        version -> handler.post(() -> callback.accept(version.projectId, "modrinth")),
                        err -> handler.post(() -> callback.accept(null, null)));
            } catch (Exception e) {
                handler.post(() -> callback.accept(null, null));
            }
        }).start();
    }

    /** Downloads the picked version into the same subfolder/disabled-state as the file it replaces. */
    private void switchInstalledContentVersion(Object mod, String oldFileName, ModVersion.VersionFile newFile) {
        boolean wasDisabled = oldFileName.endsWith(".disabled");
        String targetName = wasDisabled ? newFile.filename + ".disabled" : newFile.filename;

        com.maxjubayeryt.modbundle.ui.M3ProgressDialog progress = new com.maxjubayeryt.modbundle.ui.M3ProgressDialog(this);
        progress.setTitle("Switching version\u2026");
        progress.show();

        ModDownloader.DownloadCallback callback = new ModDownloader.DownloadCallback() {
            public void onProgress(String fileName, int percent) { handler.post(() -> progress.setMessage(percent + "%")); }
            public void onSuccess(String fileName) {
                handler.post(() -> {
                    progress.dismiss();
                    if (mod instanceof androidx.documentfile.provider.DocumentFile) ((androidx.documentfile.provider.DocumentFile) mod).delete();
                    else if (mod instanceof java.io.File) ((java.io.File) mod).delete();
                    refreshInstalled();
                    Toast.makeText(MainActivity.this, "Switched to " + newFile.filename, Toast.LENGTH_SHORT).show();
                });
            }
            public void onError(String error) {
                handler.post(() -> { progress.dismiss(); Toast.makeText(MainActivity.this, "Switch failed: " + error, Toast.LENGTH_SHORT).show(); });
            }
        };

        Uri instanceUri = prefs.getInstanceUri();
        if (instanceUri != null) {
            downloader.downloadMod(newFile, instanceUri, currentInstalledType, null, getSelectedVersion(), getSelectedLoader(), callback);
        } else {
            java.io.File instanceDir = getLegacyInstanceDir();
            if (instanceDir == null) { progress.dismiss(); Toast.makeText(this, "No instance folder set", Toast.LENGTH_SHORT).show(); return; }
            java.io.File subDir = new java.io.File(instanceDir, currentInstalledType);
            downloader.downloadMod(newFile, subDir, null, getSelectedVersion(), getSelectedLoader(), callback);
        }
    }

    /** Builds a File/DocumentFile reference for a specific file in a subfolder of the active instance. */
    private Object resolveInstalledFile(String subFolder, String fileName) {
        Uri instanceUri = prefs.getInstanceUri();
        if (instanceUri != null && "content".equals(instanceUri.getScheme())) {
            androidx.documentfile.provider.DocumentFile dir =
                    androidx.documentfile.provider.DocumentFile.fromTreeUri(this, instanceUri);
            if (dir == null) return null;
            androidx.documentfile.provider.DocumentFile sub = dir.findFile(subFolder);
            return sub != null ? sub.findFile(fileName) : null;
        }
        java.io.File instanceDir = getLegacyInstanceDir();
        if (instanceDir == null) return null;
        java.io.File f = new java.io.File(new java.io.File(instanceDir, subFolder), fileName);
        return f.exists() ? f : null;
    }

    private void performUpdate(Object mod, com.maxjubayeryt.modbundle.utils.ModMetadata meta) {
        if (meta.latestFileUrl == null) return;
        String oldFileName = (mod instanceof androidx.documentfile.provider.DocumentFile)
                ? ((androidx.documentfile.provider.DocumentFile) mod).getName() : ((java.io.File) mod).getName();
        com.maxjubayeryt.modbundle.model.ModVersion.VersionFile file = new com.maxjubayeryt.modbundle.model.ModVersion.VersionFile();
        file.url = meta.latestFileUrl; file.filename = meta.latestFileName; file.primary = true;
        if (mod instanceof androidx.documentfile.provider.DocumentFile) ((androidx.documentfile.provider.DocumentFile) mod).delete();
        else if (mod instanceof java.io.File) ((java.io.File) mod).delete();
        final int rowIndex = installedMods.indexOf(mod); // captured before delete, position doesn't move
        // Was hardcoded to "mods" here regardless of which tab the update came from — an
        // update for a resource pack or shader pack was silently re-downloaded into the
        // mods folder instead of its own. currentInstalledType is the actual destination.
        // Declared here (before the callback below, which references it) rather than after
        // it — this used to be declared later in the method, which doesn't compile since
        // the callback captures it before it's in scope.
        final String destType = currentInstalledType;
        if (oldFileName != null) TaskTracker.begin("update-" + oldFileName, "Updating " + oldFileName);

        // Inline per-row spinner instead of a dialog that blocks the whole screen for one
        // mod's update — see setUpdating() in InstalledModsAdapter.
        if (oldFileName != null) installedAdapter.setUpdating(oldFileName, true);

        com.maxjubayeryt.modbundle.utils.ModDownloader.DownloadCallback callback = new com.maxjubayeryt.modbundle.utils.ModDownloader.DownloadCallback() {
            public void onProgress(String fileName, int percent) {}
            public void onSuccess(String fileName) {
                handler.post(() -> {
                    if (oldFileName != null) { installedAdapter.setUpdating(oldFileName, false); TaskTracker.end("update-" + oldFileName); }
                    // Remove this mod's update entry from cache. Entries are keyed by the
                    // installed (old) filename, so removing only by the new name left the
                    // stale hasUpdate entry behind — which kept Update All visible forever.
                    installedAdapter.getMetaCache().remove(meta.latestFileName);
                    if (oldFileName != null) installedAdapter.getMetaCache().remove(oldFileName);
                    installedAdapter.getMetaCache().remove(fileName);
                    if (oldFileName != null) com.maxjubayeryt.modbundle.utils.ContentNameResolver.invalidate(oldFileName);
                    // Swaps in the new file reference at the same row instead of a full
                    // refreshInstalled() re-scan + notifyDataSetChanged() of everything —
                    // that full re-fetch was what made the whole Installed tab visibly
                    // flash/reload after updating just one piece of content.
                    Object newFile = resolveInstalledFile(destType, fileName);
                    if (rowIndex >= 0 && newFile != null) {
                        refreshSingleInstalledItem(mod, newFile);
                    } else {
                        refreshInstalled(); // couldn't resolve the new file — fall back safely
                    }
                    refreshUpdateAllVisibility();
                    Toast.makeText(MainActivity.this, "Updated!", Toast.LENGTH_SHORT).show();
                });
            }
            public void onError(String error) { handler.post(() -> {
                if (oldFileName != null) { installedAdapter.setUpdating(oldFileName, false); TaskTracker.end("update-" + oldFileName); }
                refreshUpdateAllVisibility();
                Toast.makeText(MainActivity.this, "Update failed", Toast.LENGTH_SHORT).show();
            }); }
        };
        // Get instance loader/version for correct update download
        String upLoader = "", upVersion = "";
        Uri instanceUri = prefs.getInstanceUri();
        if (instanceUri != null) {
            String ipath = "file".equals(instanceUri.getScheme()) ? instanceUri.getPath() : instanceUri.toString();
            if (ipath != null) {
                upLoader = instanceNameStore.getLoader(ipath);
                upVersion = instanceNameStore.getVersion(ipath);
            }
        }
        final String finalUpLoader = upLoader.isEmpty() ? getSelectedLoader() : upLoader;
        final String finalUpVersion = upVersion.isEmpty() ? getSelectedVersion() : upVersion;

        if (instanceUri != null && "content".equals(instanceUri.getScheme())) {
            downloader.downloadMod(file, instanceUri, destType, null, finalUpVersion, finalUpLoader, callback);
        } else {
            java.io.File instanceDir = getLegacyInstanceDir();
            if (instanceDir != null) downloader.downloadMod(file, new java.io.File(instanceDir, destType), null, finalUpVersion, finalUpLoader, callback);
        }
    }

    /**
     * Updates one row in place instead of re-scanning the instance folder and calling
     * notifyDataSetChanged() on the whole list — which is what was making the entire
     * Installed tab visibly flash/reload after toggling or updating a single piece of
     * content. Matches Copper's own pattern (notifyItemChanged per action, not a blanket
     * refresh) rather than ModBundle's previous full-refresh-after-everything approach.
     */
    private void refreshSingleInstalledItem(Object oldRef, Object newRef) {
        int index = installedMods.indexOf(oldRef);
        if (index < 0) { refreshInstalled(); return; } // shouldn't happen; fall back safely
        if (oldRef != newRef) installedMods.set(index, newRef);
        installedAdapter.notifyItemChanged(index);
        if (tvInstalledCount != null) tvInstalledCount.setText(installedMods.size() + " files");
    }

    private void refreshInstalled() {
        // listFiles() on SAF DocumentFile trees (and even plain File I/O for large mod
        // folders) is genuinely slow — each call is effectively a synchronous IPC round
        // trip to the DocumentsProvider. Running it on the main thread is why opening the
        // Installed tab (and refreshing it after every disable/update) used to freeze the
        // UI. It's moved to a background executor here; the tab this result belongs to is
        // captured up front so a stale result from a since-abandoned tab switch is dropped
        // instead of overwriting the list for whichever tab is now showing.
        final String requestedType = currentInstalledType;
        final String listToken = TaskTracker.newToken("list");
        TaskTracker.begin(listToken, "Loading content…");
        if ("worlds".equals(requestedType)) { TaskTracker.end(listToken); refreshWorlds(); return; }
        if ("screenshots".equals(requestedType)) { TaskTracker.end(listToken); refreshScreenshots(); return; }
        // Coming back from Worlds/Screenshots: their panes must not stay visible
        // under/beside the file list (weight siblings in the same column).
        if (worldsRecycler != null) worldsRecycler.setVisibility(View.GONE);
        if (screenshotsRecycler != null) screenshotsRecycler.setVisibility(View.GONE);
        if (emptyWorlds != null) emptyWorlds.setVisibility(View.GONE);
        if (emptyScreenshots != null) emptyScreenshots.setVisibility(View.GONE);
        final String listFolder = "datapacks".equals(requestedType) && currentWorld != null
                ? "saves/" + currentWorld + "/datapacks" : requestedType;
        // Only show the loading placeholder for a genuinely empty first load. For a quick
        // refresh after pausing/updating/deleting one item, the list already has data —
        // showing the recycler AND the loading placeholder at the same time (both as
        // weight=1 siblings) is exactly what was splitting the screen in half with a
        // spinner floating below a truncated list. Those quick refreshes now just update
        // the list in place with no visual interruption at all.
        boolean coldLoad = installedMods.isEmpty();
        if (coldLoad) {
            installedLoading.setVisibility(View.VISIBLE);
            installedRecycler.setVisibility(View.GONE);
            emptyInstalled.setVisibility(View.GONE);
        }
        sListExecutor.execute(() -> {
            List<Object> collected = new ArrayList<>();
            try {
                Uri instanceUri = prefs.getInstanceUri();
                if (instanceUri != null && "content".equals(instanceUri.getScheme())) {
                    if ("datapacks".equals(requestedType) || !listContentFast(instanceUri, requestedType, collected)) {
                        // Slow path, only if the bulk query isn't usable for this provider.
                        androidx.documentfile.provider.DocumentFile instanceDir = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, instanceUri);
                        if (instanceDir != null) {
                            androidx.documentfile.provider.DocumentFile subDir = instanceDir;
                            for (String segment : listFolder.split("/")) {
                                if (subDir == null) break;
                                subDir = subDir.findFile(segment);
                            }
                            if (subDir != null) {
                                for (androidx.documentfile.provider.DocumentFile f : subDir.listFiles()) {
                                    String name = f.getName();
                                    if (name != null && (name.endsWith(".jar") || name.endsWith(".zip") || name.endsWith(".disabled"))) {
                                        com.maxjubayeryt.modbundle.utils.FileInfoCache.put(f.getUri().toString(), name, f.length());
                                        collected.add(f);
                                    }
                                }
                            }
                        }
                    }
                } else {
                    java.io.File instanceDir2 = getLegacyInstanceDir();
                    if (instanceDir2 != null) {
                        java.io.File subDir = new java.io.File(instanceDir2, listFolder);
                        if (subDir.exists()) {
                            java.io.File[] files = subDir.listFiles();
                            if (files != null) {
                                for (java.io.File f : files) {
                                    String name = f.getName();
                                    if (name.endsWith(".jar") || name.endsWith(".zip") || name.endsWith(".disabled")) collected.add(f);
                                }
                            }
                        }
                    }
                }
            } catch (Exception e) { /* fall through with whatever was collected */ }

            // Enumeration order isn't stable (it changes after a rename), so sort by filename.
            // Names come from the bulk-query cache, so this no longer does a provider round trip
            // per comparison.
            collected.sort((a, b) -> {
                String nameA = (a instanceof androidx.documentfile.provider.DocumentFile)
                        ? com.maxjubayeryt.modbundle.utils.FileInfoCache.name((androidx.documentfile.provider.DocumentFile) a) : ((java.io.File) a).getName();
                String nameB = (b instanceof androidx.documentfile.provider.DocumentFile)
                        ? com.maxjubayeryt.modbundle.utils.FileInfoCache.name((androidx.documentfile.provider.DocumentFile) b) : ((java.io.File) b).getName();
                if (nameA == null) nameA = "";
                if (nameB == null) nameB = "";
                return nameA.compareToIgnoreCase(nameB);
            });

            handler.post(() -> {
                TaskTracker.end(listToken);
                if (!requestedType.equals(currentInstalledType)) return; // user switched tabs while this was loading
                // Show the content right now, without any icon/name resolution competing with
                // the first layout pass; those are switched on once the rows are on screen.
                installedAdapter.setEnrichmentEnabled(false);
                installedLoading.setVisibility(View.GONE);
                installedRecycler.setVisibility(View.VISIBLE);
                installedMods.clear();
                installedMods.addAll(collected);
                installedAdapter.notifyDataSetChanged();
                if (tvInstalledCount != null) tvInstalledCount.setText("datapacks".equals(requestedType) && currentWorld != null
                        ? currentWorld + ": " + installedMods.size() + " datapacks" : installedMods.size() + " files");
                emptyInstalled.setText("datapacks".equals(requestedType)
                        ? "No datapacks in this world yet\nImport a .zip datapack" : "No " + installedTypeLabel(requestedType).toLowerCase(java.util.Locale.US) + " installed yet");
                emptyInstalled.setVisibility(installedMods.isEmpty() ? View.VISIBLE : View.GONE);
                // View.post runs after the pending layout/draw pass, i.e. once the list is visible.
                installedRecycler.post(() -> {
                    if (!requestedType.equals(currentInstalledType)) return;
                    installedAdapter.setEnrichmentEnabled(true);
                });
                // Identifying files for the Browse "Installed" badges hashes every file; it is
                // purely background bookkeeping, so let icons/names go first.
                handler.postDelayed(() -> {
                    if (requestedType.equals(currentInstalledType) && !"datapacks".equals(requestedType)) backfillInstalledIndex(requestedType, collected);
                }, 3000);
            });
        });
    }

    /**
     * Lists a SAF instance's content folder with two ContentResolver queries total (one to find
     * the sub-folder, one for its children) that return id, name and size together, instead of
     * DocumentFile's findFile()/listFiles() which cost an extra provider round trip for every
     * entry's name and again for every size. Returns false if the bulk query isn't usable.
     */
    private boolean listContentFast(Uri treeUri, String subFolder, List<Object> out) {
        try {
            String rootDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri);
            String subDocId = null;
            String[] projection = {
                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                android.provider.DocumentsContract.Document.COLUMN_SIZE,
                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
            };
            Uri rootChildren = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId);
            try (android.database.Cursor c = getContentResolver().query(rootChildren, projection, null, null, null)) {
                if (c == null) return false;
                while (c.moveToNext()) {
                    if (subFolder.equals(c.getString(1))
                            && android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(3))) {
                        subDocId = c.getString(0);
                        break;
                    }
                }
            }
            if (subDocId == null) return true; // no such folder: genuinely empty
            Uri children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, subDocId);
            try (android.database.Cursor c = getContentResolver().query(children, projection, null, null, null)) {
                if (c == null) return false;
                while (c.moveToNext()) {
                    String name = c.getString(1);
                    if (name == null || !(name.endsWith(".jar") || name.endsWith(".zip") || name.endsWith(".disabled"))) continue;
                    Uri docUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0));
                    long size = c.isNull(2) ? 0L : c.getLong(2);
                    androidx.documentfile.provider.DocumentFile df = androidx.documentfile.provider.DocumentFile.fromSingleUri(this, docUri);
                    if (df == null) continue;
                    com.maxjubayeryt.modbundle.utils.FileInfoCache.put(docUri.toString(), name, size);
                    out.add(df);
                }
            }
            return true;
        } catch (Exception e) {
            out.clear();
            return false;
        }
    }

    /**
     * Recognises content that was installed before InstalledIndex existed (or installed by
     * something other than this app), so Browse can show Installed/Update for it too — not
     * just for things installed through the app's own quick-install/download flow.
     *
     * Hash-identifies whichever installed files this instance doesn't already have an index
     * entry for, the same way Check Updates does, and records what it finds. Runs quietly in
     * the background; results land whenever they land; nothing here is time-critical since
     * it's filling in *already-installed* state, not something a person is waiting on.
     */
    private void backfillInstalledIndex(String subFolder, List<Object> files) {
        String instanceKey = getActiveInstancePath();
        if (instanceKey == null || files.isEmpty()) return;
        com.maxjubayeryt.modbundle.utils.ContentUpdateChecker checker = new com.maxjubayeryt.modbundle.utils.ContentUpdateChecker();
        for (Object file : files) {
            String fileName = (file instanceof androidx.documentfile.provider.DocumentFile)
                    ? ((androidx.documentfile.provider.DocumentFile) file).getName() : ((java.io.File) file).getName();
            if (fileName == null) continue;
            String normalized = fileName.endsWith(".disabled") ? fileName.substring(0, fileName.length() - 9) : fileName;
            // Already resolved to some project — skip re-hashing/re-resolving it on every
            // refresh. Without this, opening the Installed tab after a disable/enable would
            // re-run a hash + network lookup for every file in the folder each time.
            if (installedIndex.isFileNameIndexed(instanceKey, normalized)) continue;
            sBgExecutor.execute(() -> {
                com.maxjubayeryt.modbundle.utils.ContentUpdateChecker.ResultCallback onResult = result -> {
                    if (result == null || result.projectId == null) return;
                    if (normalized.equals(installedIndex.getInstalledFileName(instanceKey, result.projectId))) return; // already known
                    installedIndex.record(instanceKey, result.projectId, normalized, result.latestVersionName);
                    handler.post(() -> { if (modAdapter != null) modAdapter.clearStateCache(); });
                };
                try {
                    if (file instanceof androidx.documentfile.provider.DocumentFile) {
                        checker.check(this, (androidx.documentfile.provider.DocumentFile) file, "", "", onResult);
                    } else {
                        checker.check((java.io.File) file, "", "", onResult);
                    }
                } catch (Exception ignored) { }
            });
        }
    }

    private java.io.File getLegacyInstanceDir() {
        Uri uri = prefs.getInstanceUri();
        if (uri == null) return null;
        if ("file".equals(uri.getScheme())) return new java.io.File(uri.getPath());
        if ("content".equals(uri.getScheme())) {
            String path = getRealPathFromUri(uri);
            if (path != null) return new java.io.File(path);
        }
        return null;
    }

    private String getRealPathFromUri(Uri uri) {
        try {
            String docId = android.provider.DocumentsContract.getTreeDocumentId(uri);
            if (docId == null) return null;
            docId = java.net.URLDecoder.decode(docId, "UTF-8");
            if (docId.startsWith("raw:")) {
                return docId.substring(4);
            }
            String[] split = docId.split(":", 2);
            if (split.length == 0) return null;
            String volume = split[0];
            String pathPart = split.length > 1 ? split[1] : "";
            if (volume.isEmpty()) return null;
            if ("primary".equalsIgnoreCase(volume)) {
                if (pathPart.isEmpty()) return android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
                return android.os.Environment.getExternalStorageDirectory().getAbsolutePath() + "/" + pathPart;
            }
            if (pathPart.isEmpty()) {
                return "/storage/" + volume;
            }
            return "/storage/" + volume + "/" + pathPart;
        } catch (Exception e) {}
        return null;
    }

    private java.io.File getTargetDirLegacy() {
        java.io.File instanceDir = getLegacyInstanceDir();
        if (instanceDir == null) return null;
        String sub = "resourcepack".equals(currentProjectType) ? "resourcepacks" : "shader".equals(currentProjectType) ? "shaderpacks" : "mods";
        java.io.File target = new java.io.File(instanceDir, sub);
        if (!target.exists()) target.mkdirs();
        return target;
    }


    // ---- Worlds, datapacks, screenshots, import (Installed tab) ----

    private void ensureWorldAndScreenshotAdapters() {
        if (worldAdapter == null) {
            worldAdapter = new WorldAdapter(new WorldAdapter.Listener() {
                public void onWorldClick(WorldAdapter.Entry entry) {
                    if (isTwoPane()) showWorldPreview(entry); else openDatapacks(entry);
                }
                public void onDatapacks(WorldAdapter.Entry entry) { openDatapacks(entry); }
                public void onExport(WorldAdapter.Entry entry) { exportWorld(entry); }
                public void onDelete(WorldAdapter.Entry entry) { confirmDeleteWorld(entry); }
            });
            if (worldsRecycler != null) {
                worldsRecycler.setLayoutManager(new LinearLayoutManager(this));
                worldsRecycler.setItemAnimator(AnimationManager.expressiveItemAnimator());
                worldsRecycler.setAdapter(worldAdapter);
            }
        }
        if (screenshotAdapter == null) {
            screenshotAdapter = new ScreenshotAdapter(new ScreenshotAdapter.Listener() {
                public void onShotClick(java.io.File file) {
                    if (isTwoPane()) showShotPreview(file); else showScreenshot(file);
                }
                public boolean onShotLongClick(java.io.File file) { confirmDeleteScreenshot(file); return true; }
            });
            if (screenshotsRecycler != null) {
                int cols = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ? 3 : 2;
                screenshotsRecycler.setLayoutManager(new GridLayoutManager(this, cols));
                screenshotsRecycler.setItemAnimator(AnimationManager.expressiveItemAnimator());
                screenshotsRecycler.setAdapter(screenshotAdapter);
            }
        }
    }

    private void showOnlyInstalledPane(View recycler, View empty) {
        if (installedRecycler != null) installedRecycler.setVisibility(View.GONE);
        if (installedLoading != null) installedLoading.setVisibility(View.GONE);
        if (emptyInstalled != null) emptyInstalled.setVisibility(View.GONE);
        if (worldsRecycler != null) worldsRecycler.setVisibility(recycler == worldsRecycler ? View.VISIBLE : View.GONE);
        if (screenshotsRecycler != null) screenshotsRecycler.setVisibility(recycler == screenshotsRecycler ? View.VISIBLE : View.GONE);
        if (emptyWorlds != null) emptyWorlds.setVisibility(empty == emptyWorlds ? View.VISIBLE : View.GONE);
        if (emptyScreenshots != null) emptyScreenshots.setVisibility(empty == emptyScreenshots ? View.VISIBLE : View.GONE);
    }

    private void refreshWorlds() {
        final String token = TaskTracker.newToken("worlds");
        TaskTracker.begin(token, "Loading worlds…");
        ensureWorldAndScreenshotAdapters();
        final String requestedType = currentInstalledType;
        showOnlyInstalledPane(worldsRecycler, null);
        if (tvInstalledCount != null) tvInstalledCount.setText("Loading worlds…");
        sListExecutor.execute(() -> {
            final java.io.File gameDir = getLegacyInstanceDir();
            final java.util.List<WorldAdapter.Entry> loaded = new ArrayList<>();
            String error = null;
            if (gameDir == null) {
                error = "Worlds need an instance folder with a file path";
            } else {
                for (java.io.File dir : WorldFileUtils.listWorlds(gameDir)) {
                    loaded.add(new WorldAdapter.Entry(dir, WorldFileUtils.folderSize(dir),
                            new java.io.File(dir, WorldFileUtils.LEVEL_DAT).lastModified()));
                }
            }
            final String errorText = error;
            handler.post(() -> {
                TaskTracker.end(token);
                if (!requestedType.equals(currentInstalledType)) return;
                if (errorText != null) {
                    Toast.makeText(MainActivity.this, errorText, Toast.LENGTH_LONG).show();
                    if (emptyWorlds != null) { emptyWorlds.setText(errorText); showOnlyInstalledPane(null, emptyWorlds); }
                    if (tvInstalledCount != null) tvInstalledCount.setText("0 worlds");
                    return;
                }
                worldAdapter.setEntries(loaded);
                showOnlyInstalledPane(worldsRecycler, loaded.isEmpty() ? emptyWorlds : null);
                if (tvInstalledCount != null) tvInstalledCount.setText(loaded.size() + (loaded.size() == 1 ? " world" : " worlds"));
            });
        });
    }

    private void refreshScreenshots() {
        final String token = TaskTracker.newToken("screenshots");
        TaskTracker.begin(token, "Loading screenshots…");
        ensureWorldAndScreenshotAdapters();
        final String requestedType = currentInstalledType;
        showOnlyInstalledPane(screenshotsRecycler, null);
        if (tvInstalledCount != null) tvInstalledCount.setText("Loading screenshots…");
        sListExecutor.execute(() -> {
            final java.io.File gameDir = getLegacyInstanceDir();
            final java.util.List<java.io.File> loaded = new ArrayList<>();
            String error = null;
            if (gameDir == null) error = "Screenshots need an instance folder with a file path";
            else loaded.addAll(Arrays.asList(WorldFileUtils.listScreenshots(gameDir)));
            final String errorText = error;
            handler.post(() -> {
                TaskTracker.end(token);
                if (!requestedType.equals(currentInstalledType)) return;
                if (errorText != null) {
                    Toast.makeText(MainActivity.this, errorText, Toast.LENGTH_LONG).show();
                    if (emptyScreenshots != null) { emptyScreenshots.setText(errorText); showOnlyInstalledPane(null, emptyScreenshots); }
                    if (tvInstalledCount != null) tvInstalledCount.setText("0 screenshots");
                    return;
                }
                screenshotAdapter.setShots(loaded);
                showOnlyInstalledPane(screenshotsRecycler, loaded.isEmpty() ? emptyScreenshots : null);
                if (tvInstalledCount != null) tvInstalledCount.setText(loaded.size() + (loaded.size() == 1 ? " screenshot" : " screenshots"));
            });
        });
    }

    private void openDatapacks(WorldAdapter.Entry entry) {
        currentWorld = entry.dir.getName();
        currentInstalledType = "datapacks";
        switchInstalledTab();
        refreshInstalled();
    }

    private void exportWorld(WorldAdapter.Entry entry) {
        Toast.makeText(this, "Zipping world…", Toast.LENGTH_SHORT).show();
        sBgExecutor.execute(() -> {
            java.io.File zip = new java.io.File(getCacheDir(), entry.dir.getName() + ".zip");
            try {
                WorldFileUtils.zipFolder(entry.dir, zip);
                handler.post(() -> shareFile(zip, "application/zip"));
            } catch (Exception e) {
                handler.post(() -> Toast.makeText(MainActivity.this, "Export failed", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void confirmDeleteWorld(WorldAdapter.Entry entry) {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Delete world?")
                .setMessage("Delete \"" + entry.dir.getName() + "\" and everything in it, including its datapacks?")
                .setPositiveButton("Delete", (d, w) -> sBgExecutor.execute(() -> {
                    WorldFileUtils.deleteRecursively(entry.dir);
                    handler.post(() -> refreshWorlds());
                }))
                .setNegativeButton("Cancel", null).show();
    }

    private void confirmDeleteScreenshot(java.io.File file) {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Delete screenshot?")
                .setMessage("Delete \"" + file.getName() + "\"?")
                .setPositiveButton("Delete", (d, w) -> {
                    if (file.delete()) refreshScreenshots();
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void shareFile(java.io.File file, String mime) {
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mime);
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share"));
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't share this file", Toast.LENGTH_SHORT).show();
        }
    }

    private void showScreenshot(java.io.File file) {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xF2000000);
        ImageView picture = new ImageView(this);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        com.bumptech.glide.Glide.with(this).load(file).into(picture);

        android.app.Dialog dialog = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(android.view.Gravity.CENTER);
        bar.setBackgroundColor(0x80000000);
        Button share = new Button(this);
        share.setText("Share");
        share.setOnClickListener(v -> shareFile(file, "image/*"));
        Button delete = new Button(this);
        delete.setText("Delete");
        delete.setOnClickListener(v -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Delete screenshot?")
                .setMessage("Delete \"" + file.getName() + "\"?")
                .setPositiveButton("Delete", (d2, w2) -> { if (file.delete()) { dialog.dismiss(); refreshScreenshots(); } })
                .setNegativeButton("Cancel", null).show());
        int margin = (int) (8 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(margin, margin, margin, margin);
        bar.addView(share, lp);
        bar.addView(delete, lp);
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM));
        dialog.setContentView(root);
        picture.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void showWorldPreview(WorldAdapter.Entry entry) {
        String meta = android.text.format.Formatter.formatShortFileSize(this, entry.size) + " · "
                + android.text.format.DateFormat.getMediumDateFormat(this).format(new java.util.Date(entry.lastPlayed));
        showDetailPreview(new java.io.File(entry.dir, "icon.png"), R.drawable.ic_world, entry.dir.getName(), meta,
                entry.dir.getAbsolutePath(),
                "Datapacks", () -> openDatapacks(entry),
                "Export", () -> exportWorld(entry));
    }

    private void showShotPreview(java.io.File file) {
        String meta = android.text.format.Formatter.formatShortFileSize(this, file.length()) + " · "
                + android.text.format.DateFormat.getMediumDateFormat(this).format(new java.util.Date(file.lastModified()));
        showDetailPreview(file, null, file.getName(), meta, file.getAbsolutePath(),
                "Share", () -> shareFile(file, "image/*"),
                "Delete", () -> confirmDeleteScreenshot(file));
    }

    // ---- Import downloaded/local content files into the current Installed tab ----

    private String requiredExtensionFor(String type) {
        if ("mods".equals(type)) return ".jar";
        return ".zip";
    }

    private java.io.File importDestDir(String type, java.io.File gameDir) {
        if ("worlds".equals(type)) return WorldFileUtils.savesDir(gameDir);
        if ("datapacks".equals(type) && currentWorld != null) return WorldFileUtils.datapacksDir(gameDir, currentWorld);
        return new java.io.File(gameDir, type);
    }

    private void launchImport() {
        if ("screenshots".equals(currentInstalledType)) return;
        if ("datapacks".equals(currentInstalledType) && currentWorld == null) {
            Toast.makeText(this, "Open a world first to import its datapacks", Toast.LENGTH_SHORT).show();
            return;
        }
        importRequestType = currentInstalledType;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/java-archive", "application/octet-stream"});
        startActivityForResult(intent, REQUEST_IMPORT);
    }

    private String queryDisplayName(Uri uri) {
        String name = null;
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignored) {}
        if (name == null) name = uri.getLastPathSegment();
        return name != null ? name : "imported.zip";
    }

    private void onImportPicked(Uri uri) {
        if (uri == null) return;
        final String type = importRequestType != null ? importRequestType : currentInstalledType;
        final String pickedName = queryDisplayName(uri);
        final String ext = requiredExtensionFor(type);
        if (!pickedName.toLowerCase(java.util.Locale.US).endsWith(ext)) {
            Toast.makeText(this, "Expected a " + ext + " file for " + installedTypeLabel(type), Toast.LENGTH_LONG).show();
            return;
        }
        final String importToken = TaskTracker.newToken("import");
        TaskTracker.begin(importToken, "Importing " + pickedName);
        Toast.makeText(this, "Importing…", Toast.LENGTH_SHORT).show();
        sBgExecutor.execute(() -> {
            boolean ok = false;
            String error = null;
            try {
                java.io.File gameDir = getLegacyInstanceDir();
                if (gameDir != null) {
                    if ("worlds".equals(type)) {
                        java.io.File temp = new java.io.File(getCacheDir(), "world_import_" + System.nanoTime() + ".zip");
                        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
                             java.io.OutputStream out = new java.io.FileOutputStream(temp)) {
                            if (in == null) throw new java.io.IOException("Could not open the file");
                            WorldFileUtils.copy(in, out);
                        }
                        WorldFileUtils.extractWorldZip(temp, WorldFileUtils.savesDir(gameDir), "World");
                        temp.delete();
                        ok = true;
                    } else {
                        java.io.File dir = importDestDir(type, gameDir);
                        if (!dir.exists()) dir.mkdirs();
                        java.io.File dest = new java.io.File(dir, pickedName);
                        int n = 1;
                        while (dest.exists()) {
                            String base = pickedName.substring(0, pickedName.length() - ext.length());
                            dest = new java.io.File(dir, base + " (" + (n++) + ")" + ext);
                        }
                        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
                             java.io.OutputStream out = new java.io.FileOutputStream(dest)) {
                            if (in == null) throw new java.io.IOException("Could not open the file");
                            WorldFileUtils.copy(in, out);
                        }
                        ok = true;
                    }
                } else if ("content".equals(prefs.getInstanceUri() != null ? prefs.getInstanceUri().getScheme() : "")) {
                    ok = importViaSaf(uri, pickedName, type);
                    if (!ok) error = "Importing worlds needs a file-path instance folder; other content was not imported either";
                } else {
                    error = "No instance folder set";
                }
            } catch (Exception e) {
                error = e.getMessage() != null ? e.getMessage() : "Import failed";
            }
            final boolean success = ok;
            final String failText = error;
            handler.post(() -> {
                TaskTracker.end(importToken);
                if (success) {
                    Toast.makeText(MainActivity.this, "Imported " + pickedName, Toast.LENGTH_SHORT).show();
                    if (currentInstalledType.equals(type)) refreshInstalled();
                } else {
                    Toast.makeText(MainActivity.this, failText != null ? failText : "Import failed", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private boolean importViaSaf(Uri uri, String pickedName, String type) throws Exception {
        if ("worlds".equals(type)) return false;
        Uri instanceUri = prefs.getInstanceUri();
        androidx.documentfile.provider.DocumentFile dir = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, instanceUri);
        if (dir == null) return false;
        String[] segments = "datapacks".equals(type) && currentWorld != null
                ? new String[]{"saves", currentWorld, "datapacks"} : new String[]{type};
        for (String segment : segments) {
            androidx.documentfile.provider.DocumentFile next = dir.findFile(segment);
            if (next == null) next = dir.createDirectory(segment);
            if (next == null) return false;
            dir = next;
        }
        String name = pickedName;
        String ext = requiredExtensionFor(type);
        int n = 1;
        while (dir.findFile(name) != null) {
            String base = pickedName.substring(0, Math.max(0, pickedName.length() - ext.length()));
            name = base + " (" + (n++) + ")" + ext;
        }
        androidx.documentfile.provider.DocumentFile created = dir.createFile("application/octet-stream", name);
        if (created == null) return false;
        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
             java.io.OutputStream out = getContentResolver().openOutputStream(created.getUri())) {
            if (in == null || out == null) return false;
            WorldFileUtils.copy(in, out);
        }
        return true;
    }

    // ---- Custom theme color picker / lightness & darkness ----

    private SeekBar.OnSeekBarChangeListener themeSeekListener(boolean lightness) {
        return new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {}
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {
                if (lightness) {
                    int v = sb.getProgress() - 2;
                    if (v != prefs.getCustomLightness()) { prefs.saveCustomLightness(v); recreate(); }
                } else {
                    int v = sb.getProgress();
                    if (v != prefs.getCustomDarkness()) { prefs.saveCustomDarkness(v); recreate(); }
                }
            }
        };
    }

    private void showCustomColorDialog() {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_theme_color, null);
        View previewPrimary = content.findViewById(R.id.theme_color_preview_primary);
        View previewContainer = content.findViewById(R.id.theme_color_preview_container);
        View previewTertiary = content.findViewById(R.id.theme_color_preview_tertiary);
        View previewSurface = content.findViewById(R.id.theme_color_preview_surface);
        SeekBar hueBar = content.findViewById(R.id.theme_color_hue);
        SeekBar lightnessBar = content.findViewById(R.id.theme_color_lightness);
        SeekBar darknessBar = content.findViewById(R.id.theme_color_darkness);
        TextView lightnessLabel = content.findViewById(R.id.theme_color_lightness_label);
        TextView darknessLabel = content.findViewById(R.id.theme_color_darkness_label);
        android.widget.EditText hexEdit = content.findViewById(R.id.theme_color_hex);

        float density = getResources().getDisplayMetrics().density;
        int[] hueColors = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
        android.graphics.drawable.GradientDrawable rainbow = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, hueColors);
        rainbow.setCornerRadius(14 * density);
        rainbow.setSize(-1, (int) (14 * density));
        hueBar.setBackground(new android.graphics.drawable.InsetDrawable(rainbow,
                (int) (14 * density), (int) (7 * density), (int) (14 * density), (int) (7 * density)));
        // White bar thumb on the rainbow track
        android.graphics.drawable.GradientDrawable hueThumb = new android.graphics.drawable.GradientDrawable();
        hueThumb.setColor(0xFFFFFFFF);
        hueThumb.setCornerRadius(2 * density);
        hueThumb.setSize(Math.round(4 * density), Math.round(28 * density));
        hueBar.setThumb(hueThumb);

        boolean dark = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        final int[] selected = {prefs.getCustomColor() | 0xFF000000};
        final boolean[] updating = {false};
        lightnessBar.setProgress(prefs.getCustomLightness() + ThemeManager.MAX_LIGHTNESS);
        darknessBar.setProgress(prefs.getCustomDarkness());

        java.util.function.Supplier<Float> hueOfSelected = () -> {
            float[] hsv = new float[3];
            android.graphics.Color.colorToHSV(selected[0], hsv);
            return hsv[0];
        };
        Runnable refreshPreview = () -> {
            float hue = hueOfSelected.get();
            int lightness = lightnessBar.getProgress() - ThemeManager.MAX_LIGHTNESS;
            int darkness = darknessBar.getProgress();
            setPreviewColor(previewPrimary, hsl(hue, 0.55f, clampTone(ThemeManager.accentTone(dark ? 80 : 40, lightness, dark))));
            setPreviewColor(previewContainer, hsl(hue, 0.5f, clampTone(ThemeManager.accentTone(dark ? 30 : 90, lightness, dark))));
            setPreviewColor(previewTertiary, hsl((hue + 60) % 360, 0.35f, clampTone(ThemeManager.accentTone(dark ? 80 : 40, lightness, dark))));
            setPreviewColor(previewSurface, hsl(hue, 0.12f, clampTone(ThemeManager.backgroundTone(darkness, dark))));
            lightnessLabel.setText("Accent lightness: " + (lightness > 0 ? "+" + lightness : String.valueOf(lightness)));
            darknessLabel.setText("Background darkness: " + darkness);
        };
        SeekBar.OnSeekBarChangeListener toneListener = new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) { if (fromUser) refreshPreview.run(); }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        };
        lightnessBar.setOnSeekBarChangeListener(toneListener);
        darknessBar.setOnSeekBarChangeListener(toneListener);

        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(selected[0], hsv);
        hueBar.setProgress(Math.min(359, Math.round(hsv[0])));
        hexEdit.setText(String.format(java.util.Locale.ROOT, "#%06X", selected[0] & 0xFFFFFF));
        refreshPreview.run();

        hueBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                float[] cur = new float[3];
                android.graphics.Color.colorToHSV(selected[0], cur);
                selected[0] = android.graphics.Color.HSVToColor(new float[]{progress, cur[1], cur[2]});
                updating[0] = true;
                hexEdit.setText(String.format(java.util.Locale.ROOT, "#%06X", selected[0] & 0xFFFFFF));
                updating[0] = false;
                refreshPreview.run();
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        hexEdit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                if (updating[0]) return;
                String text = s.toString().replace("#", "");
                if (text.length() != 6) return;
                try {
                    int color = android.graphics.Color.parseColor("#" + text) | 0xFF000000;
                    selected[0] = color;
                    float[] parsed = new float[3];
                    android.graphics.Color.colorToHSV(color, parsed);
                    hueBar.setProgress(Math.min(359, Math.round(parsed[0])));
                    refreshPreview.run();
                } catch (IllegalArgumentException ignored) {}
            }
        });

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Custom color")
                .setView(content)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    prefs.saveCustomColor(selected[0] | 0xFF000000);
                    prefs.saveCustomLightness(lightnessBar.getProgress() - ThemeManager.MAX_LIGHTNESS);
                    prefs.saveCustomDarkness(darknessBar.getProgress());
                    recreate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton("Reset", (d, w) -> {
                    prefs.saveCustomColor(ThemeManager.DEFAULT_CUSTOM_COLOR);
                    prefs.saveCustomLightness(0);
                    prefs.saveCustomDarkness(0);
                    recreate();
                })
                .show();
    }

    private static int clampTone(double tone) {
        return (int) Math.max(0, Math.min(100, Math.round(tone)));
    }

    private static int hsl(float hue, float saturation, int tone) {
        float l = tone / 100f;
        float c = (1f - Math.abs(2f * l - 1f)) * saturation;
        float x = c * (1f - Math.abs(((hue / 60f) % 2f) - 1f));
        float m = l - c / 2f;
        float r, g, b;
        int sector = (int) (hue / 60f) % 6;
        switch (sector) {
            case 0: r = c; g = x; b = 0; break;
            case 1: r = x; g = c; b = 0; break;
            case 2: r = 0; g = c; b = x; break;
            case 3: r = 0; g = x; b = c; break;
            case 4: r = x; g = 0; b = c; break;
            default: r = c; g = 0; b = x; break;
        }
        return android.graphics.Color.rgb(
                Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255));
    }

    private void setPreviewColor(View view, int color) {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(16 * getResources().getDisplayMetrics().density);
        view.setBackground(drawable);
    }

    private void openFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_FOLDER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_FOLDER && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

            Uri saveUri = null;
            String instPath = null;
            boolean instContent = false;
            Uri preferred = resolvePreferredInstanceUri(uri);
            if (preferred != null && "file".equals(preferred.getScheme())) {
                java.io.File instanceDir = new java.io.File(preferred.getPath());
                if (instanceDir.exists() && instanceDir.isDirectory()) {
                    saveUri = preferred;
                    instPath = instanceDir.getAbsolutePath();
                }
            }
            if (instPath == null) {
                // Fallback to SAF if file path cannot be resolved
                String realPath = getRealPathFromUri(uri);
                if (realPath != null) {
                    java.io.File instanceDir = new java.io.File(realPath);
                    if (instanceDir.exists() && instanceDir.isDirectory()) {
                        saveUri = uri;
                        instPath = instanceDir.getAbsolutePath();
                    }
                }
            }
            if (instPath == null) {
                saveUri = uri;
                instPath = uri.toString();
                instContent = true;
            }
            requestInstanceSetup(saveUri, instPath, instContent, uri);
            return;
        }

        if (requestCode == REQUEST_IMPORT && resultCode == RESULT_OK && data != null) {
            onImportPicked(data.getData());
            return;
        }

        if (requestCode == REQUEST_LOGO && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null || pendingLogoInstancePath == null) return;
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            instanceNameStore.setLogo(pendingLogoInstancePath, uri.toString());
            instanceAdapter.notifyDataSetChanged();
            pendingLogoInstancePath = null;
        }
    }

    private void updateFolderLabel() {
        Uri uri = prefs.getInstanceUri();
        if (tvFolderPath == null) return;
        if (uri == null) {
            tvFolderPath.setText("No folder selected");
            return;
        }
        String label = uri.getLastPathSegment();
        if (label == null || label.isEmpty()) {
            label = getUriDisplayName(uri);
        }
        tvFolderPath.setText(label != null ? label : uri.toString());
    }

    private String getUriDisplayName(Uri uri) {
        if (uri == null) return null;
        try {
            androidx.documentfile.provider.DocumentFile file = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, uri);
            if (file != null && file.getName() != null) return file.getName();
        } catch (Exception ignored) {}
        return uri.getLastPathSegment();
    }

    private void showFolderPickerPrompt() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Choose Folder")
            .setMessage("Select your instance folder.")
            .setPositiveButton("Choose", (d, w) -> openFolderPicker())
            .setNegativeButton("Later", null).show();
    }

    /**
     * Syncs the browse screen's loader/game-version spinners (and therefore search/update
     * filtering) to whatever loader+version were saved for this instance, so switching
     * instances doesn't leave Browse filtered against the previous instance's loader/MC
     * version. Falls back to leaving the spinners untouched when the instance has no
     * saved loader/version yet (e.g. it was never edited via "Edit Instance").
     */
    private void applyInstanceFilters(String path) {
        String savedLoader = instanceNameStore.getLoader(path);
        String savedVersion = instanceNameStore.getVersion(path);
        boolean changed = false;
        if (savedLoader != null && !savedLoader.isEmpty()) { currentLoader = savedLoader; changed = true; }
        if (savedVersion != null && !savedVersion.isEmpty()) { currentGameVersion = savedVersion; changed = true; }
        if (changed) { saveFilters(); searchMods(true); }
    }

    /**
     * Replaces the old always-visible Modrinth/CurseForge toggle, Mods/Res Packs/Shaders
     * toggle, and version/loader spinners with a single dialog opened from the filter
     * icon next to the search bar. All the underlying state (useCurseForge,
     * currentProjectType, currentGameVersion, currentLoader, includeSnapshots) is
     * unchanged — only how it's edited moved.
     */
    private void showFilterDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_filters, null);
        Spinner spSource = dialogView.findViewById(R.id.filter_spinner_source);
        Spinner spContentType = dialogView.findViewById(R.id.filter_spinner_content_type);
        Spinner spVersion = dialogView.findViewById(R.id.filter_spinner_version);
        Spinner spLoader = dialogView.findViewById(R.id.filter_spinner_loader);
        com.google.android.material.materialswitch.MaterialSwitch swSnapshots = dialogView.findViewById(R.id.filter_switch_snapshots);

        boolean curseForgeAvailable = com.maxjubayeryt.modbundle.api.CurseForgeApi.isEnabled();
        String[] sources = {"Modrinth", "CurseForge"};
        ArrayAdapter<String> sourceAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, sources);
        sourceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spSource.setAdapter(sourceAdapter);
        spSource.setSelection(useCurseForge ? 1 : 0);
        if (!curseForgeAvailable) spSource.setEnabled(false);

        String[] contentTypes = {"Mods", "Resource Packs", "Shaders", "Datapacks", "Worlds"};
        String[] contentTypeValues = {"mod", "resourcepack", "shader", "datapack", "world"};
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, contentTypes);
        typeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spContentType.setAdapter(typeAdapter);
        spContentType.setSelection(Math.max(0, Arrays.asList(contentTypeValues).indexOf(currentProjectType)));

        ArrayAdapter<String> loaderAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, LOADERS);
        loaderAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spLoader.setAdapter(loaderAdapter);
        int loaderIdx = Arrays.asList(LOADERS).indexOf(currentLoader.isEmpty() ? "Any" : currentLoader);
        spLoader.setSelection(Math.max(0, loaderIdx));

        swSnapshots.setChecked(includeSnapshots);

        // Version list depends on the snapshot toggle, so it's (re)loaded both on open and
        // whenever the switch flips, keeping the currently selected version if it's still
        // present in the new list.
        api.getGameVersions(includeSnapshots, versions -> handler.post(() -> {
            ArrayAdapter<String> vAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, versions);
            vAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spVersion.setAdapter(vAdapter);
            int idx = versions.indexOf(currentGameVersion.isEmpty() ? "Any" : currentGameVersion);
            if (idx >= 0) spVersion.setSelection(idx);
        }), err -> {});

        swSnapshots.setOnCheckedChangeListener((btn, checked) -> {
            api.getGameVersions(checked, versions -> handler.post(() -> {
                ArrayAdapter<String> vAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, versions);
                vAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                String previouslySelected = spVersion.getSelectedItem() != null ? spVersion.getSelectedItem().toString() : "Any";
                spVersion.setAdapter(vAdapter);
                int idx = versions.indexOf(previouslySelected);
                spVersion.setSelection(idx >= 0 ? idx : 0);
            }), err -> {});
        });

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Filters")
                .setView(dialogView)
                .setPositiveButton("Apply", (d, w) -> {
                    if (curseForgeAvailable) useCurseForge = spSource.getSelectedItemPosition() == 1;
                    currentProjectType = contentTypeValues[spContentType.getSelectedItemPosition()];
                    if ("world".equals(currentProjectType)) {
                        // Modrinth has no world project type; worlds live on CurseForge.
                        if (curseForgeAvailable) {
                            useCurseForge = true;
                        } else {
                            Toast.makeText(MainActivity.this, "Worlds need CurseForge (no API key configured)", Toast.LENGTH_LONG).show();
                        }
                    }
                    Object loaderSel = spLoader.getSelectedItem();
                    currentLoader = loaderSel != null ? loaderSel.toString() : "Any";
                    Object versionSel = spVersion.getSelectedItem();
                    currentGameVersion = versionSel != null ? versionSel.toString() : "Any";
                    includeSnapshots = swSnapshots.isChecked();
                    saveFilters();
                    // Install/Update states were resolved against the previous filter.
                    if (modAdapter != null) modAdapter.clearStateCache();
                    searchMods(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveFilters() { prefs.saveFilters(getSelectedVersion(), getSelectedLoader()); }

    private Runnable pendingMetaCacheRefresh;
    /**
     * Coalesces bursts of per-mod update-check results into a single
     * notifyDataSetChanged() ~150ms after the last one arrives, instead of one full
     * RecyclerView rebind per result (see checkUpdates()).
     */
    private void scheduleMetaCacheRefresh() {
        if (pendingMetaCacheRefresh != null) handler.removeCallbacks(pendingMetaCacheRefresh);
        pendingMetaCacheRefresh = () -> { installedAdapter.notifyDataSetChanged(); pendingMetaCacheRefresh = null; };
        handler.postDelayed(pendingMetaCacheRefresh, 150);
    }
    private void updateTaskPill() {
        if (taskPill == null) return;
        int count = TaskTracker.count();
        if (count <= 0) { taskPill.setVisibility(View.GONE); return; }
        taskPill.setVisibility(View.VISIBLE);
        if (taskPillLabel != null) {
            if (count > 1) {
                taskPillLabel.setText(count + " tasks in progress");
            } else {
                String label = TaskTracker.latestLabel();
                int progress = TaskTracker.latestProgress();
                CharSequence text = label != null ? label : "Working…";
                if (progress >= 0) text = text + " · " + progress + "%";
                taskPillLabel.setText(text);
            }
        }
        if (taskPillCount != null) {
            taskPillCount.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
            taskPillCount.setText(String.valueOf(count));
        }
    }

    /** Tap on the app-bar task indicator: list everything currently running. */
    private void showTasksDialog() {
        java.util.List<String> tasks = TaskTracker.snapshotLabels();
        if (tasks.isEmpty()) return;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Tasks in progress")
                .setItems(tasks.toArray(new String[0]), null)
                .setPositiveButton("Close", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        TaskTracker.removeListener(taskPillListener);
        super.onDestroy();
    }

    private String getSelectedVersion() {
        return "Any".equalsIgnoreCase(currentGameVersion) ? "" : currentGameVersion;
    }
    private String getSelectedLoader() {
        return "Any".equalsIgnoreCase(currentLoader) ? "" : currentLoader.toLowerCase();
    }
}
