/*#######################################################
 *
 *   Maintained 2017-2025 by Gregor Santner <gsantner AT mailbox DOT org>
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.model;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Environment;
import android.text.TextUtils;
import android.util.Pair;

import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.StringRes;

import net.gsantner.markor.ApplicationObject;
import net.gsantner.markor.BuildConfig;
import net.gsantner.markor.R;
import net.gsantner.markor.activity.MarkorBaseActivity;
import net.gsantner.markor.format.FormatRegistry;
import net.gsantner.markor.util.MarkorContextUtils;
import net.gsantner.markor.sync.SyncHistory;
import net.gsantner.markor.sync.SyncOptions;
import net.gsantner.markor.sync.SyncUtil;
import net.gsantner.markor.util.ShortcutUtils;
import net.gsantner.opoc.format.GsTextUtils;
import net.gsantner.opoc.frontend.filebrowser.GsFileBrowserListAdapter;
import net.gsantner.opoc.model.GsSharedPreferencesPropertyBackend;
import net.gsantner.opoc.util.GsCollectionUtils;
import net.gsantner.opoc.util.GsContextUtils;
import net.gsantner.opoc.util.GsFileUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import other.de.stanetz.jpencconverter.PasswordStore;

@SuppressWarnings({"SameParameterValue", "WeakerAccess", "FieldCanBeLocal"})
public class AppSettings extends GsSharedPreferencesPropertyBackend {
    /**
     * Name of the application data directory inside the notebook directory
     */
    public static final String APP_DIR_NAME = ".markor";

    private final SharedPreferences _prefCache;
    private final SharedPreferences _prefHistory;
    public static Boolean _isDeviceGoodHardware = null;
    private final MarkorContextUtils _cu;

    public static AppSettings get(final Context context) {
        if (context instanceof MarkorBaseActivity) {
            return ((MarkorBaseActivity) context).getAppSettings();
        } else if (context != null) {
            return new AppSettings(context);
        } else {
            return ApplicationObject.settings();
        }
    }

    public AppSettings(final Context context) {
        super(context, SHARED_PREF_APP);
        _prefCache = context.getSharedPreferences("cache", Context.MODE_PRIVATE);
        _prefHistory = context.getSharedPreferences("history", Context.MODE_PRIVATE);
        _cu = new MarkorContextUtils(context);
        _isDeviceGoodHardware = _cu.isDeviceGoodHardware(context);

        if (getInt(R.string.pref_key__basic_color_scheme__bg_light, -999) == -999) {
            setEditorBasicColor(true, R.color.white, R.color.dark_grey);
            setEditorBasicColor(false, R.color.dark_grey, R.color.light__background);
        }
    }

    public boolean isLoadLastDirectoryAtStartup() {
        return getBool(R.string.pref_key__load_last_directory_at_startup, false);
    }

    public boolean isPreferViewMode() {
        return getBool(R.string.pref_key__is_preview_first, false);
    }

    public void setNotebookDirectory(final File file) {
        final File oldNotebook = getNotebookDirectory();
        setString(R.string.pref_key__notebook_directory, GsFileUtils.getPath(file));
        if (isUsingDefaultTodoQuickNote()) {
            // Todo and QuickNote follow the notebook directory
            moveAppFile(oldNotebook, file, rstr(R.string.todo_default_filename));
            moveAppFile(oldNotebook, file, rstr(R.string.quicknote_default_filename));
        }
    }

    public File getNotebookDirectory() {
        return new File(getString(R.string.pref_key__notebook_directory, getDefaultNotebookFile().getAbsolutePath()));
    }

    public File getDefaultNotebookFile() {
        // Independent of the app name, so that all builds use the same default folder
        return GsFileUtils.join(
                Environment.getExternalStorageDirectory(),
                "Documents",
                rstr(R.string.notebook_default_dirname));
    }

    /**
     * Application data directory inside the notebook directory.
     * Holds the todo and quicknote documents as well as all sync/backup state.
     * It is hidden from the file browser by default (dot-prefixed).
     */
    public File getAppDirectory() {
        return GsFileUtils.join(getNotebookDirectory(), APP_DIR_NAME);
    }

    public File getQuickNoteFile() {
        if (isUsingDefaultTodoQuickNote()) {
            return getDefaultQuickNoteFile();
        }
        return new File(getString(R.string.pref_key__quicknote_filepath, getDefaultQuickNoteFile().getAbsolutePath()));
    }

    public void setQuickNoteFile(final File file) {
        setString(R.string.pref_key__quicknote_filepath, GsFileUtils.getPath(file));
        setUsingDefaultTodoQuickNote(false);
    }

    public File getDefaultQuickNoteFile() {
        return GsFileUtils.join(getAppDirectory(), rstr(R.string.quicknote_default_filename));
    }

    public File getTodoFile() {
        if (isUsingDefaultTodoQuickNote()) {
            return getDefaultTodoFile();
        }
        return new File(getString(R.string.pref_key__todo_filepath, getDefaultTodoFile().getAbsolutePath()));
    }

    public void setTodoFile(final File file) {
        setString(R.string.pref_key__todo_filepath, GsFileUtils.getPath(file));
        setUsingDefaultTodoQuickNote(false);
    }

    public File getDefaultTodoFile() {
        return GsFileUtils.join(getAppDirectory(), rstr(R.string.todo_default_filename));
    }

    /**
     * @return true if todo and quicknote are stored in the app directory ({@link #APP_DIR_NAME})
     * inside the notebook directory, false if custom locations are used
     */
    public boolean isUsingDefaultTodoQuickNote() {
        return getBool(R.string.pref_key__use_default_todo_quicknote, true);
    }

    public void setUsingDefaultTodoQuickNote(final boolean value) {
        setBool(R.string.pref_key__use_default_todo_quicknote, value);
    }

    /**
     * Move the current todo/quicknote documents into the app directory and use the default location.
     * Existing files are moved, never overwritten.
     */
    public void useDefaultTodoQuickNoteLocation() {
        final File appDir = getAppDirectory();
        if (appDir != null) {
            appDir.mkdirs();
        }
        moveFileIfExists(getQuickNoteFile(), getDefaultQuickNoteFile());
        moveFileIfExists(getTodoFile(), getDefaultTodoFile());
        remove(R.string.pref_key__quicknote_filepath);
        remove(R.string.pref_key__todo_filepath);
        setUsingDefaultTodoQuickNote(true);
    }

    /**
     * One time migration after the app update: documents that were stored directly in the
     * notebook directory are moved into the app directory. Documents with a user chosen
     * (custom) location are kept where they are.
     */
    public void migrateTodoQuickNoteFiles() {
        if (getBool(R.string.pref_key__todo_quicknote_migrated_v1, false)) {
            return;
        }
        final boolean hasCustomQuickNote = !TextUtils.isEmpty(getString(R.string.pref_key__quicknote_filepath, null));
        final boolean hasCustomTodo = !TextUtils.isEmpty(getString(R.string.pref_key__todo_filepath, null));
        if (hasCustomQuickNote || hasCustomTodo) {
            // User picked a custom location - respect it
            setUsingDefaultTodoQuickNote(false);
        } else {
            moveFileIfExists(new File(getNotebookDirectory(), rstr(R.string.quicknote_default_filename)), getDefaultQuickNoteFile());
            moveFileIfExists(new File(getNotebookDirectory(), rstr(R.string.todo_default_filename)), getDefaultTodoFile());
        }
        setBool(R.string.pref_key__todo_quicknote_migrated_v1, true);
    }

    private static void moveAppFile(final File oldNotebook, final File newNotebook, final String name) {
        if (oldNotebook == null || newNotebook == null || oldNotebook.equals(newNotebook)) {
            return;
        }
        moveFileIfExists(GsFileUtils.join(oldNotebook, APP_DIR_NAME, name), GsFileUtils.join(newNotebook, APP_DIR_NAME, name));
    }

    /**
     * Move a file, never overwriting an already existing target file
     */
    private static void moveFileIfExists(final File src, final File dst) {
        if (src == null || dst == null || src.equals(dst) || !src.exists()) {
            return;
        }
        final File parent = dst.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        if (dst.exists()) {
            return; // Keep both, do not destroy data
        }
        GsFileUtils.renameFile(src, dst);
    }

    public File getSnippetsDirectory() {
        final File _default = new File(getNotebookDirectory(), ".app/snippets");
        final File snf = new File(getString(R.string.pref_key__snippet_directory_path, _default.getAbsolutePath()));
        return snf.isDirectory() && snf.canRead() ? snf : _default;
    }

    public void setSnippetDirectory(final File folder) {
        setString(R.string.pref_key__snippet_directory_path, GsFileUtils.getPath(folder));
    }

    public String getFontFamily() {
        return getString(R.string.pref_key__font_family, rstr(R.string.default_font_family));
    }

    public int getFontSize() {
        return getInt(R.string.pref_key__editor_font_size, 15);
    }

    private int getDefaultViewFontSize() {
        int size = getInt(R.string.pref_key__view_font_size, -1);
        return size < 2 ? getFontSize() : size;
    }

    public void setDocumentViewFontSize(final String path, int size) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_VIEW_FONT_SIZE + path, size);
        }
    }

    public int getDocumentViewFontSize(final String path) {
        final int _default = getDefaultViewFontSize();
        if (!fexists(path)) {
            return _default;
        } else {
            return getInt(PREF_PREFIX_VIEW_FONT_SIZE + path, _default);
        }
    }

    public boolean isHighlightingEnabled() {
        return getBool(R.string.pref_key__is_highlighting_activated, true);
    }

    public boolean isLineNumbersEnabled() {
        return getBool(R.string.pref_key__enable_line_numbers, false);
    }

    public void setLineNumbersEnabled(boolean enabled) {
        setBool(R.string.pref_key__enable_line_numbers, enabled);
    }

    public boolean isDynamicHighlightingEnabled() {
        return getBool(R.string.pref_key__is_dynamic_highlighting_activated, true);
    }

    public int getMarkdownHighlightingDelay() {
        return getInt(R.string.pref_key__markdown__hl_delay_v2, 650);
    }

    public int getAsciidocHighlightingDelay() {
        return getInt(R.string.pref_key__asciidoc__hl_delay, 650);
    }

    public int getOrgmodeHighlightingDelay() {
        return getInt(R.string.pref_key__orgmode__hl_delay, 650);
    }

    public boolean isMarkdownHighlightLineEnding() {
        return getBool(R.string.pref_key__markdown__highlight_lineending_two_or_more_space, false);
    }

    public boolean isAsciidocHighlightLineEnding() {
        return getBool(R.string.pref_key__asciidoc__highlight_lineending_hard_line_break, false);
    }

    public boolean isHighlightCodeMonospaceFont() {
        return getBool(R.string.pref_key__highlight_code_monospace_font, false);
    }

    public boolean isHighlightCodeBlock() {
        return !getBool(R.string.pref_key__highlight_code_block_disabled, false);
    }

    public int getHighlightingDelayTodoTxt() {
        return getInt(R.string.pref_key__todotxt__hl_delay, 870);
    }

    public boolean isRenderRtl() {
        return getBool(R.string.pref_key__is_render_rtl, false);
    }

    public boolean isMarkdownMathEnabled() {
        return getBool(R.string.pref_key__markdown_render_math, false);
    }

    public List<String> getMarkdownShownYamlFrontMatterKeys() {
        String pref = getString(R.string.pref_key__markdown_always_shown_yaml_front_matter_keys, "title,tags,date");
        List<String> keys = new ArrayList<>(Arrays.asList(pref.replace(" ", "").split(",\\s*")));
        keys.removeAll(Arrays.asList("", null));
        return keys;
    }

    public boolean isMarkdownNewlineNewparagraphEnabled() {
        return getBool(R.string.pref_key__markdown_newline_newparagraph, false);
    }

    public boolean isMarkdownTableOfContentsEnabled() {
        return getMarkdownTableOfContentLevels().length > 0;
    }

    public int[] getMarkdownTableOfContentLevels() {
        final List<String> v = getStringSet(R.string.pref_key__markdown_table_of_contents_enabled_levels, Collections.emptyList());
        int[] ret = new int[v.size()];
        for (int i = 0; i < v.size(); i++) {
            ret[i] = Integer.parseInt(v.get(i));
        }
        return ret;
    }

    public boolean isHideSystemStatusbar() {
        return getBool(R.string.pref_key__theming_hide_system_statusbar, false);
    }

    public boolean isSpecialFileLaunchersEnabled() {
        if (BuildConfig.IS_TEST_BUILD) {
            return false;
        }
        return getBool(R.string.pref_key__is_launcher_for_special_files_enabled, false);
    }

    public boolean isKeepScreenOn() {
        return getBool(R.string.pref_key__is_keep_screen_on, !BuildConfig.IS_TEST_BUILD);
    }

    public boolean isDisallowScreenshots() {
        return getBool(R.string.pref_key__is_disallow_screenshots, false);
    }

    public String getLanguage() {
        return getString(R.string.pref_key__language, "");
    }

    public void setRecreateMainRequired(boolean value) {
        setBool(R.string.pref_key__is_main_recreate_required, value);
    }

    public boolean isRecreateMainRequired() {
        boolean ret = getBool(R.string.pref_key__is_main_recreate_required, false);
        setBool(R.string.pref_key__is_main_recreate_required, false);
        return ret;
    }

    private final String PREF_PREFIX_FOLDER_SORT_ORDER = "PREF_PREFIX_FOLDER_SORT_ORDER";

    /**
     * Set sort order for a folder or globally.
     * Passing null as folder will set the global sort order.
     * Passing null as sortOrder will remove the sort order for the folder (revert to global).
     *
     * @param folder    Folder to set the sort order for
     * @param sortOrder Sort order to set
     */
    public void setFolderSortOrder(final @Nullable File folder, final @Nullable GsFileUtils.SortOrder sortOrder) {
        if (folder == null && sortOrder == null) {
            return;
        }

        // Null folders have empty suffix
        final String key = PREF_PREFIX_FOLDER_SORT_ORDER + GsFileUtils.getPath(folder);

        if (sortOrder == null) {
            remove(key);
            return;
        }

        setString(key, sortOrder.toString());
    }

    /**
     * Get sort order for a folder or globally.
     * If no sort order is set for the folder, the global sort order is returned.
     * If folder is null, the global sort order is returned.
     *
     * @param folder
     * @return
     */
    public GsFileUtils.SortOrder getFolderSortOrder(final @Nullable File folder) {
        // Null folders have empty suffix
        final String path = GsFileUtils.getPath(folder);
        final String key = PREF_PREFIX_FOLDER_SORT_ORDER + path;
        String json = getString(key, null);

        final boolean isFolderLocal = !GsTextUtils.isNullOrEmpty(path) && json != null;

        if (!isFolderLocal) {
            json = getString(PREF_PREFIX_FOLDER_SORT_ORDER, null);
        }

        final GsFileUtils.SortOrder order = GsFileUtils.SortOrder.fromString(json);
        order.isFolderLocal = isFolderLocal;
        return order;
    }

    public boolean isShowSettingsOptionInMainToolbar() {
        return false; // getBool(R.string.pref_key__show_settings_option_in_main_toolbar, true);
    }

    public boolean isHighlightingHexColorEnabled() {
        return getBool(R.string.pref_key__is_highlighting_for_hexcolor_activated, false);
    }

    public boolean isTodoAppendProConOnEndEnabled() {
        return getBool(R.string.pref_key__todotxt__append_contexts_and_projects_on_end_of_task, true);
    }

    public boolean isTodoAddCompletionDateEnabled() {
        return getBool(R.string.pref_key__todotxt__add_completion_date_for_todos, true);
    }

    public boolean isAppCurrentVersionFirstStart(boolean doSet) {
        int value = getInt(R.string.pref_key__app_first_start_current_version, -1);
        if (doSet) {
            setInt(R.string.pref_key__app_first_start_current_version, BuildConfig.VERSION_CODE);
        }
        return value != BuildConfig.VERSION_CODE;
    }

    public float getEditorLineSpacing() {
        return getInt(R.string.pref_key__editor_line_spacing, 100) / 100f;
    }

    public String getLastTodoUsedArchiveFilename() {
        return getString(R.string.pref_key__todotxt__last_used_archive_filename, "todo.archive.txt");
    }

    public boolean isEditorStartOnBotttom() {
        return getBool(R.string.pref_key__editor_start_editing_on_bottom, false);
    }

    public boolean isEditorStartEditingInCenter() {
        return getBool(R.string.pref_key__editor_start_editing_in_center, false);
    }

    public int getEditorActionButtonItemPadding() {
        return getInt(R.string.pref_key__editor_textaction_bar_item_padding, 6);
    }

    public boolean isDisableSpellingRedUnderline() {
        return getBool(R.string.pref_key__editor_disable_spelling_red_underline, true);
    }

    public void addRecentFile(final File file) {
        if (!listFileInRecents(file)) {
            return;
        }
        final String path = GsFileUtils.getPath(file);
        if (!file.equals(getTodoFile()) && !file.equals(getQuickNoteFile())) {
            ArrayList<String> recent = getRecentDocuments();
            recent.add(0, path);
            recent.remove(GsFileUtils.getPath(getTodoFile()));
            recent.remove(GsFileUtils.getPath(getQuickNoteFile()));
            recent.remove("");
            recent.remove(null);

            setInt(path, getInt(path, 0, _prefCache) + 1, _prefCache);
            setRecentDocuments(recent);
        }
        ShortcutUtils.setShortcuts(_context);
    }

    public void setFavouriteFiles(final Collection<File> files) {
        final Set<String> set = new LinkedHashSet<>();
        for (final File f : files) {
            if (GsFileUtils.exists(f)) {
                set.add(GsFileUtils.getPath(f));
            }
        }

        setStringList(R.string.pref_key__favourite_files, GsCollectionUtils.map(set, p -> p));
    }

    public void setFavouriteFile(final File file, final boolean favourite) {
        final Set<File> favourites = getFavouriteFiles();
        if (favourite) {
            favourites.add(file);
        } else {
            favourites.remove(file);
        }
        setFavouriteFiles(favourites);
    }

    public void toggleFavouriteFile(final File file) {
        setFavouriteFile(file, !getFavouriteFiles().contains(file));
    }

    private static final String PREF_PREFIX_EDIT_POS_CHAR = "PREF_PREFIX_EDIT_POS_CHAR";
    private static final String PREF_PREFIX_EDIT_SCROLL_Y = "PREF_PREFIX_EDIT_SCROLL_Y";
    private static final String PREF_PREFIX_EDIT_HEIGHT = "PREF_PREFIX_EDIT_HEIGHT";
    private static final String PREF_PREFIX_WRAP_STATE = "PREF_PREFIX_WRAP_STATE";
    private static final String PREF_PREFIX_HIGHLIGHT_STATE = "PREF_PREFIX_HIGHLIGHT_STATE";
    private static final String PREF_PREFIX_PREVIEW_STATE = "PREF_PREFIX_PREVIEW_STATE";
    private static final String PREF_PREFIX_INDENT_SIZE = "PREF_PREFIX_INDENT_SIZE";
    private static final String PREF_PREFIX_FONT_SIZE = "PREF_PREFIX_FONT_SIZE";
    private static final String PREF_PREFIX_FILE_FORMAT = "PREF_PREFIX_FILE_FORMAT";
    private static final String PREF_PREFIX_AUTO_FORMAT = "PREF_PREFIX_AUTO_FORMAT";
    private static final String PREF_PREFIX_VIEW_SCROLL_Y = "PREF_PREFIX_VIEW_SCROLL_Y";
    private static final String PREF_PREFIX_VIEW_HEIGHT = "PREF_PREFIX_VIEW_HEIGHT";
    private static final String PREF_PREFIX_TODO_DONE_NAME = "PREF_PREFIX_TODO_DONE_NAME";
    private static final String PREF_PREFIX_LINE_NUM_STATE = "PREF_PREFIX_LINE_NUM_STATE";
    private static final String PREF_PREFIX_VIEW_FONT_SIZE = "PREF_PREFIX_VIEW_FONT_SIZE";
    private static final String PREF_PREFIX_RTL_STATE = "PREF_PREFIX_RTL_STATE";

    public void setLastTodoDoneName(final String path, final String name) {
        if (fexists(path)) {
            setString(PREF_PREFIX_TODO_DONE_NAME + path, name);
        }
    }

    public String getLastTodoDoneName(final String path) {
        final String def = getLastTodoUsedArchiveFilename();
        if (!fexists(path)) {
            return def;
        } else {
            return getString(PREF_PREFIX_TODO_DONE_NAME + path, def);
        }
    }

    public void setLastEditPosition(final String path, final int pos) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_EDIT_POS_CHAR + path, pos);
        }
    }

    public void setLastEditScrollY(final String path, final int scrollY) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_EDIT_SCROLL_Y + path, scrollY);
        }
    }

    public void setLastEditHeight(final String path, final int height) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_EDIT_HEIGHT + path, height);
        }
    }

    public int getLastEditHeight(final String path, final int def) {
        if (!fexists(path)) {
            return def;
        } else {
            return getInt(PREF_PREFIX_EDIT_HEIGHT + path, def);
        }
    }

    public int getLastEditPosition(final String path, final int def) {
        if (!fexists(path)) {
            return def;
        } else {
            return getInt(PREF_PREFIX_EDIT_POS_CHAR + path, def);
        }
    }

    public int getLastEditScrollY(final String path, final int def) {
        if (!fexists(path)) {
            return def;
        } else {
            return getInt(PREF_PREFIX_EDIT_SCROLL_Y + path, def);
        }
    }

    public void setLastViewScrollY(final String path, final int scrollY) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_VIEW_SCROLL_Y + path, scrollY);
        }
    }

    public int getLastViewScrollY(final String path, final int def) {
        if (!fexists(path)) {
            return def;
        } else {
            return getInt(PREF_PREFIX_VIEW_SCROLL_Y + path, def);
        }
    }

    public void setLastViewHeight(final String path, final int height) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_VIEW_HEIGHT + path, height);
        }
    }

    public int getLastViewHeight(final String path, final int def) {
        if (!fexists(path)) {
            return def;
        } else {
            return getInt(PREF_PREFIX_VIEW_HEIGHT + path, def);
        }
    }

    public void setDocumentWrapState(final String path, final boolean state) {
        if (fexists(path)) {
            setBool(PREF_PREFIX_WRAP_STATE + path, state);
        }
    }

    public boolean getDocumentWrapState(final String path) {
        final boolean _default = isEditorLineBreakingEnabled();
        if (!fexists(path)) {
            return _default;
        } else {
            return getBool(PREF_PREFIX_WRAP_STATE + path, _default);
        }
    }

    public void setDocumentLineNumbersEnabled(final String path, final boolean enabled) {
        if (fexists(path)) {
            setBool(PREF_PREFIX_LINE_NUM_STATE + path, enabled);
        }
    }

    public boolean getDocumentLineNumbersEnabled(final String path) {
        final boolean _default = false;
        if (!fexists(path)) {
            return _default;
        } else {
            return getBool(PREF_PREFIX_LINE_NUM_STATE + path, _default);
        }
    }

    public void setDocumentFormat(final String path, @StringRes final int format) {
        if (fexists(path) && format != FormatRegistry.FORMAT_UNKNOWN) {
            setString(PREF_PREFIX_FILE_FORMAT + path, _context.getString(format));
        }
    }

    @StringRes
    public int getDocumentFormat(final String path, final int _default) {
        if (!fexists(path)) {
            return _default;
        } else {
            final String value = getString(PREF_PREFIX_FILE_FORMAT + path, null);
            if (value == null) {
                return _default;
            }
            final int sid = _cu.getResId(_context, GsContextUtils.ResType.STRING, value);
            return sid != FormatRegistry.FORMAT_UNKNOWN ? sid : _default;
        }
    }

    public void setDocumentAutoFormatEnabled(final String path, final boolean enabled) {
        if (fexists(path)) {
            setBool(PREF_PREFIX_AUTO_FORMAT + path, enabled);
        }
    }

    public boolean getDocumentAutoFormatEnabled(final String path) {
        final boolean _default = true;
        if (!fexists(path)) {
            return _default;
        } else {
            return getBool(PREF_PREFIX_AUTO_FORMAT + path, _default);
        }
    }

    public void setDocumentRtlEnabled(final String path, final boolean enabled) {
        if (fexists(path)) {
            setBool(PREF_PREFIX_RTL_STATE + path, enabled);
        }
    }

    public boolean getDocumentRtlEnabled(final String path) {
        final boolean _default = isRenderRtl();
        if (!fexists(path)) {
            return _default;
        } else {
            return getBool(PREF_PREFIX_RTL_STATE + path, _default);
        }
    }

    public void setDocumentFontSize(final String path, final int size) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_FONT_SIZE + path, size);
        }
    }

    public int getDocumentFontSize(final String path) {
        final int _default = getFontSize();
        if (!fexists(path)) {
            return _default;
        } else {
            return getInt(PREF_PREFIX_FONT_SIZE + path, _default);
        }
    }

    public void setDocumentIndentSize(final String path, final int size) {
        if (fexists(path)) {
            setInt(PREF_PREFIX_INDENT_SIZE + path, size);
        }
    }

    public int getDocumentIndentSize(final String path) {
        final int _default = 4;
        if (!fexists(path)) {
            return _default;
        } else {
            return getInt(PREF_PREFIX_INDENT_SIZE + path, _default);
        }
    }

    public void setDocumentPreviewState(final String path, final boolean isViewMode) {
        setBool(PREF_PREFIX_PREVIEW_STATE + path, isViewMode);
    }

    public boolean getDocumentPreviewState(final String path) {
        // Use global setting as default
        final boolean _default = isPreferViewMode();
        // Always open in preview state when prefer preview mode is enabled
        if (_default || !fexists(path)) {
            return _default;
        } else {
            return getBool(PREF_PREFIX_PREVIEW_STATE + path, _default);
        }
    }

    public void setDocumentHighlightState(final String path, final boolean state) {
        setBool(PREF_PREFIX_HIGHLIGHT_STATE + path, state);
    }

    public boolean getDocumentHighlightState(final String path, final CharSequence chars) {
        final boolean lengthOk = chars != null && chars.length() < (_isDeviceGoodHardware ? 100000 : 35000);
        return getBool(PREF_PREFIX_HIGHLIGHT_STATE + path, lengthOk && isHighlightingEnabled());
    }

    private List<String> getPopularDocumentsSorted() {
        List<String> popular = getRecentDocuments();
        Collections.sort(popular, (o1, o2) -> Integer.compare(getInt(o1, 0, _prefCache), getInt(o2, 0, _prefCache)));
        return popular;
    }

    public void setPopularDocuments(List<String> v) {
        limitListTo(v, 20, true);
        setStringList(R.string.pref_key__popular_documents, v, _prefApp);
    }

    public void setRecentDocuments(List<String> v) {
        limitListTo(v, 20, true);
        setStringList(R.string.pref_key__recent_documents, v, _prefApp);
        setPopularDocuments(getPopularDocumentsSorted());
    }

    public ArrayList<String> getRecentDocuments() {
        final ArrayList<String> list = getStringList(R.string.pref_key__recent_documents);
        for (int i = 0; i < list.size(); i++) {
            if (!new File(list.get(i)).isFile()) {
                list.remove(i);
                i--;
            }
        }
        return list;
    }

    public ArrayList<File> getAsFileList(List<String> list) {
        ArrayList<File> r = new ArrayList<>();
        for (String f : list) {
            r.add(new File(f));
        }
        return r;
    }

    public static Set<File> getFileSet(final List<String> paths) {
        final Set<File> set = new LinkedHashSet<>();
        for (final String fp : paths) {
            final File f = new File(fp);
            if (GsFileUtils.exists(f)) {
                set.add(f);
            }
        }
        return set;
    }

    public Set<File> getFavouriteFiles() {
        return getFileSet(getStringList(R.string.pref_key__favourite_files));
    }

    public Set<File> getRecentFiles() {
        return getFileSet(getStringList(R.string.pref_key__recent_documents));
    }

    public Set<File> getPopularFiles() {
        return getFileSet(getStringList(R.string.pref_key__popular_documents));
    }

    public String getInjectedHeader() {
        return getString(R.string.pref_key__inject_to_head, rstr(R.string.inject_to_head_default));
    }

    public String getInjectedBody() {
        return getString(R.string.pref_key__inject_to_body, "");
    }

    public boolean isEditorHistoryEnabled() {
        return true;//getBool(R.string.pref_key__editor_history_enabled3, true);
    }

    public @ColorInt int getEditorForegroundColor() {
        final boolean night = GsContextUtils.instance.isDarkModeEnabled(_context);
        return getInt(night ? R.string.pref_key__basic_color_scheme__fg_dark : R.string.pref_key__basic_color_scheme__fg_light, rcolor(R.color.primary_text));
    }

    public @ColorInt int getEditorBackgroundColor() {
        final boolean night = GsContextUtils.instance.isDarkModeEnabled(_context);
        int c = getInt(night ? R.string.pref_key__basic_color_scheme__bg_dark : R.string.pref_key__basic_color_scheme__bg_light, rcolor(R.color.background));
        if (getAppThemeName().contains("black")) {
            c = Color.BLACK;
        }
        return c;
    }

    public void applyAppTheme() {
        GsContextUtils.instance.applyDayNightTheme(getString(R.string.pref_key__app_theme, getAppThemeName()));
    }

    public String getAppThemeName() {
        return getString(R.string.pref_key__app_theme, _context.getString(R.string.app_theme_system));
    }

    public boolean isFlatTopBottomBarColorEnabled() {
        return getBool(R.string.pref_key__ui_flat_top_bottom_bars, false);
    }

    public boolean isMainBottomBarTabTitlesShown() {
        return getBool(R.string.pref_key__main_bottom_bar_show_tab_titles, true);
    }

    public boolean isFileBrowserDividerEnabled() {
        return getBool(R.string.pref_key__file_browser_show_dividers, true);
    }

    public @ColorInt int getUiBackgroundColor() {
        if (getAppThemeName().contains("black")) {
            return Color.BLACK;
        }
        return rcolor(R.color.background);
    }

    public @ColorInt int getConfiguredBarBackgroundColor() {
        return isFlatTopBottomBarColorEnabled() ? getUiBackgroundColor() : rcolor(R.color.primary);
    }

    public void setEditorBasicColor(boolean forDarkMode, @ColorRes int fgColor, @ColorRes int bgColor) {
        int resIdFg = forDarkMode ? R.string.pref_key__basic_color_scheme__fg_dark : R.string.pref_key__basic_color_scheme__fg_light;
        int resIdBg = forDarkMode ? R.string.pref_key__basic_color_scheme__bg_dark : R.string.pref_key__basic_color_scheme__bg_light;
        setInt(resIdFg, rcolor(fgColor));
        setInt(resIdBg, rcolor(bgColor));
    }

    public boolean isMultiWindowEnabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return getBool(R.string.pref_key__is_multi_window_enabled, false);
        } else {
            return false;
        }
    }

    public boolean isSearchQueryCaseSensitive() {
        return getBool(R.string.pref_key__is_search_query_case_sensitive, false);
    }

    public void setSearchQueryCaseSensitivity(final boolean isQuerySensitive) {
        setBool(R.string.pref_key__is_search_query_case_sensitive, isQuerySensitive);
    }

    public boolean isSearchQueryUseRegex() {
        return getBool(R.string.pref_key__is_search_query_use_regex, false);
    }

    public void setSearchQueryRegexUsing(final boolean isUseRegex) {
        setBool(R.string.pref_key__is_search_query_use_regex, isUseRegex);
    }

    public boolean isSearchInContent() {
        return getBool(R.string.pref_key__is_search_in_content, false);
    }

    public void setSearchInContent(final boolean isSearchInContent) {
        setBool(R.string.pref_key__is_search_in_content, isSearchInContent);
    }

    public boolean isOnlyFirstContentMatch() {
        return getBool(R.string.pref_key__is_only_first_content_match, false);
    }

    public void setOnlyFirstContentMatch(final boolean isOnlyFirstContentMatch) {
        setBool(R.string.pref_key__is_only_first_content_match, isOnlyFirstContentMatch);
    }

    public int getSearchMaxDepth() {
        int depth = getIntOfStringPref(R.string.pref_key__max_search_depth, Integer.MAX_VALUE);

        if (depth == 0) {
            return Integer.MAX_VALUE;
        }

        return depth;
    }

    public List<String> getFileSearchIgnorelist() {
        String pref = getString(R.string.pref_key__filesearch_ignorelist, "");
        return Arrays.asList(pref.replace("\r", "").replace("\n\n", "\n").split("\n"));
    }

    public @IdRes
    int getAppStartupTab() {
        int i = getIntOfStringPref(R.string.pref_key__app_start_tab_v2, R.id.nav_notebook);
        switch (i) {
            case 1:
                return R.id.nav_todo;
            case 2:
                return R.id.nav_quicknote;
        }
        return R.id.nav_notebook;
    }

    public boolean isSwipeToChangeMode() {
        return getBool(R.string.pref_key__swipe_to_change_mode, false);
    }

    public boolean setFileBrowserSortFolderFirst(boolean v) {
        setBool(R.string.pref_key__filesystem_folder_first, v);
        return v;
    }


    public boolean isFileBrowserSortFolderFirst() {
        return getBool(R.string.pref_key__filesystem_folder_first, true);
    }

    public String getAppStartupFolderMenuId() {
        return getString(R.string.pref_key__app_start_folder, "notebook");
    }

    public File getFolderToLoadByMenuId(String itemId) {
        List<Pair<File, String>> appDataPublicDirs = _cu.getAppDataPublicDirs(_context, false, true, false);
        switch (itemId) {
            case "storage": {
                return new File("/storage");
            }
            case "notebook": {
                return getNotebookDirectory();
            }
            case "popular_documents": {
                return GsFileBrowserListAdapter.VIRTUAL_STORAGE_POPULAR;
            }
            case "recently_viewed_documents": {
                return GsFileBrowserListAdapter.VIRTUAL_STORAGE_RECENTS;
            }
            case "favourites": {
                return GsFileBrowserListAdapter.VIRTUAL_STORAGE_FAVOURITE;
            }
            case "appdata_private": {
                return _cu.getAppDataPrivateDir(_context);
            }
            case "internal_storage": {
                return Environment.getExternalStorageDirectory();
            }
            case "appdata_sdcard_1": {
                if (appDataPublicDirs.size() > 0) {
                    return appDataPublicDirs.get(0).first;
                }
                return Environment.getExternalStorageDirectory();
            }
            case "appdata_sdcard_2": {
                if (appDataPublicDirs.size() > 1) {
                    return appDataPublicDirs.get(1).first;
                }
                return Environment.getExternalStorageDirectory();
            }
            case "appdata_public": {
                appDataPublicDirs = _cu.getAppDataPublicDirs(_context, true, false, false);
                if (appDataPublicDirs.size() > 0) {
                    return appDataPublicDirs.get(0).first;
                }
                return _cu.getAppDataPrivateDir(_context);
            }
        }
        return getNotebookDirectory();
    }

    public int getTabWidth() {
        return getInt(R.string.pref_key__tab_width_v2, 1);
    }

    public boolean listFileInRecents(File file) {
        return getBool(GsFileUtils.getPath(file) + "_list_in_recents", true);
    }

    public void setListFileInRecents(File file, boolean value) {
        setBool(GsFileUtils.getPath(file) + "_list_in_recents", value);

        if (!value) {
            ArrayList<String> recent = getRecentDocuments();
            if (recent.contains(GsFileUtils.getPath(file))) {
                recent.remove(GsFileUtils.getPath(file));
                setRecentDocuments(recent);
            }
        }
    }

    /*public ArrayList<String> getFilesRatedWith(int rating) {
        return getFilesTaggedWith("rating_" + Integer.toString(rating));
    }

    public ArrayList<String> getFilesTaggedWith(String tag) {
        return getStringList("files_tagged_with" + tag, _prefHistory);
    }*/

    public int getRating(File file) {
        return getInt(GsFileUtils.getPath(file) + "_rating", 0);
    }

    public void setRating(File file, int value) {
        setInt(GsFileUtils.getPath(file) + "_rating", value);
    }

    public boolean isEditorLineBreakingEnabled() {
        return getBool(R.string.pref_key__editor_enable_line_breaking, true);
    }

    private List<String> _extSettingCache = null;

    public synchronized boolean isExtOpenWithThisApp(String ext) {
        if (_extSettingCache == null) {
            String pref = getString(R.string.pref_key__exts_to_always_open_in_this_app, "");
            _extSettingCache = Arrays.asList(pref.toLowerCase()
                    .replace("none", "")   // none == no ext
                    .replace(" ", "")      // remove spaces
                    .replace(",.", ",")    // remove leading dot
                    .split(","));
        }

        ext = ext.trim();
        ext = ext.startsWith(".") ? ext.substring(1) : ext;
        return _extSettingCache.contains(ext) || _extSettingCache.contains("*");
    }

    public boolean isIndentWithTabKey() {
        return getBool(R.string.pref_key__editor_tab_to_indent, false);
    }

    public boolean isStaticCursorEnabled() {
        return getBool(R.string.pref_key__editor_static_cursor, false);
    }

    public boolean isExperimentalFeaturesEnabled() {
        return getBool(R.string.pref_key__is_enable_experimental_features, BuildConfig.IS_TEST_BUILD);
    }

    public boolean isHighlightBiggerHeadings() {
        return getBool(R.string.pref_key__editor_markdown_bigger_headings_3, false);
    }

    public String getViewModeLinkColor() {
        return GsTextUtils.colorToHexString(getInt(R.string.pref_key__view_mode_link_color, Color.parseColor("#388E3C")));
    }

    public String getUnorderedListCharacter() {
        return getString(R.string.pref_key__editor_unordered_list_character, "-");
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    public char[] getDefaultPassword() {
        return new PasswordStore(getContext()).loadKey(R.string.pref_key__default_encryption_password);
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    public boolean isDefaultPasswordSet() {
        final char[] key = getDefaultPassword();
        return (key != null && key.length > 0);
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    public void setDefaultPassword(String password) {
        new PasswordStore(getContext()).storeKey(password, R.string.pref_key__default_encryption_password);
    }

    public boolean getNewFileDialogLastUsedEncryption() {
        return getBool(R.string.pref_key__new_file_dialog_lastused_encryption, false);
    }

    public void setNewFileDialogLastUsedEncryption(boolean b) {
        setBool(R.string.pref_key__new_file_dialog_lastused_encryption, b);
    }

    public boolean getNewFileDialogLastUsedUtf8Bom() {
        return getBool(R.string.pref_key__new_file_dialog_lastused_encryption, false);
    }

    public void setNewFileDialogLastUsedUtf8Bom(boolean b) {
        setBool(R.string.pref_key__new_file_dialog_lastused_encryption, b);
    }

    public String getNewFileDialogLastUsedExtension() {
        return getString(R.string.pref_key__new_file_dialog_lastused_extension, ".md");
    }

    public void setNewFileDialogLastUsedExtension(String v) {
        setString(R.string.pref_key__new_file_dialog_lastused_extension, v);
    }

    public int getNewFileDialogLastUsedType() {
        try {
            final String typeStr = getString(R.string.pref_key__new_file_dialog_lastused_type, "");
            return _cu.getResId(_context, GsContextUtils.ResType.STRING, typeStr);
        } catch (ClassCastException e) {
            return FormatRegistry.FORMAT_MARKDOWN;
        }
    }

    public void setNewFileDialogLastUsedType(final int format) {
        setString(R.string.pref_key__new_file_dialog_lastused_type, _context.getString(format));
    }

    public void setFileBrowserLastBrowsedFolder(File f) {
        setString(R.string.pref_key__file_browser_last_browsed_folder, GsFileUtils.getPath(f));
    }

    public File getFileBrowserLastBrowsedFolder() {
        return new File(getString(R.string.pref_key__file_browser_last_browsed_folder, getNotebookDirectory().getAbsolutePath()));
    }

    public boolean getSetWebViewFulldrawing(boolean... setValue) {
        final String k = "getSetWebViewFulldrawing";
        if (setValue != null && setValue.length == 1) {
            setBool(k, setValue[0]);
            return setValue[0];
        }
        return getBool(k, false);
    }

    public String getTodotxtAdditionalContextsAndProjects() {
        return getString(R.string.pref_key__todotxt__additional_projects_contexts, "+music +video @home @shop");
    }

    // Not tied to an actual settings. Just moved here for clarity.
    public int getDueDateOffset() {
        return getInt(R.string.pref_key__todotxt__due_date_offset, 3);
    }

    public boolean isWikitextDynamicNotebookRootEnabled() {
        return getBool(R.string.pref_key__wikitext_dynamic_notebook_root, false);
    }

    public boolean isOpenLinksWithChromeCustomTabs() {
        return getBool(R.string.pref_key__open_links_with_chrome_custom_tabs, true);
    }

    public String getShareIntoPrefix() {
        return getString(R.string.pref_key__share_into_format, "\\n----\\n{{text}}");
    }

    public @NonNull
    File getAttachmentFolder(final File file) {
        final File parent = file.getParentFile();
        if (parent == null) {
            return getNotebookDirectory();
        }
        final String child = getString(R.string.pref_key__attachment_folder_name, "_res").trim();
        return GsTextUtils.isNullOrEmpty(child) ? parent : new File(parent, child);
    }

    public List<Pair<String, String>> getBuiltinTemplates() {
        final List<Pair<String, String>> templates = new ArrayList<>();
        final String templateAssetDir = "templates";
        try {
            // Assuming templates are stored in res/raw directory
            final AssetManager am = _context.getAssets();
            final String[] names = am.list("templates");
            for (final String name : names) {
                try (final InputStream is = am.open(templateAssetDir + File.separator + name)) {
                    final String contents = GsFileUtils.readInputStreamFast(is, null).first;
                    templates.add(Pair.create(name, contents));
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }

        return templates;
    }

    // Read all plain text files in the snippets folder
    public List<File> getSnippetFiles() {
        final File dir = getSnippetsDirectory();
        if (dir != null && dir.isDirectory()) {
            final File[] files = dir.listFiles(f -> f.isFile()
                    && (GsFileUtils.isContentsPlainText(f) || GsFileUtils.isTextFile(f)));
            if (files != null) {
                Arrays.sort(files, (f1, f2) -> f1.getName().compareToIgnoreCase(f2.getName()));
                return Arrays.asList(files);
            }
        }
        return Collections.emptyList();
    }

    public void setTypeTemplate(final @StringRes int format, final String template) {
        final String js = getString(R.string.pref_key__filetype_template_map, "{}");
        final Map<String, String> map = GsTextUtils.jsonStringToMap(js);
        map.put(_context.getString(format), template);
        setString(R.string.pref_key__filetype_template_map, GsTextUtils.mapToJsonString(map));
    }

    public @Nullable String getTypeTemplate(final @StringRes int format) {
        final String js = getString(R.string.pref_key__filetype_template_map, "{}");
        final Map<String, String> map = GsTextUtils.jsonStringToMap(js);
        return map.get(format == 0 ? "" : _context.getString(format));
    }

    public void setTemplateTitleFormat(final String templateName, final String titleFormat) {
        final String js = getString(R.string.pref_key__template_title_format_map, "{}");
        final Map<String, String> map = GsTextUtils.jsonStringToMap(js);
        map.put(templateName, titleFormat);
        setString(R.string.pref_key__template_title_format_map, GsTextUtils.mapToJsonString(map));
    }

    public @Nullable String getTemplateTitleFormat(final String templateName) {
        final String js = getString(R.string.pref_key__template_title_format_map, "{}");
        final Map<String, String> map = GsTextUtils.jsonStringToMap(js);
        return map.get(templateName);
    }

    public Set<String> getTitleFormats() {
        final String js = getString(R.string.pref_key__title_format_list, "[]");
        final Set<String> formats = new LinkedHashSet<>(GsTextUtils.jsonStringToList(js));
        formats.addAll(Arrays.asList(
                "`yyyy-MM-dd`-{{title}}",
                "{{date}}_{{title}}",
                "{{date}}T{{time}}_{{title}}",
                "`yyyyMMddHHmmss`_{{title}}",
                "{{uuid}}"
        ));
        return formats;
    }

    public void saveTitleFormat(final String format, final int maxCount) {
        final Set<String> formats = getTitleFormats();
        final Set<String> updated = new LinkedHashSet<>(Collections.singleton(format));
        for (final String f : formats) {
            updated.add(f);
            if (updated.size() >= maxCount) {
                break;
            }
        }
        setString(R.string.pref_key__title_format_list, GsTextUtils.listToJsonString(updated));
    }

    public void setFormatShareAsLink(final boolean asLink) {
        setBool(R.string.pref_key__format_share_as_link, asLink);
    }

    public boolean getFormatShareAsLink() {
        return getBool(R.string.pref_key__format_share_as_link, true);
    }

    // ------------------------------------------------------------------------------------------
    // WebDAV and synchronization
    // ------------------------------------------------------------------------------------------

    public boolean isWebDavConfigured() {
        return !TextUtils.isEmpty(getWebDavUrl());
    }

    public String getWebDavUrl() {
        return getString(R.string.pref_key__webdav_url, "");
    }

    public void setWebDavUrl(final String value) {
        setString(R.string.pref_key__webdav_url, value != null ? value.trim() : "");
    }

    public String getWebDavUsername() {
        return getString(R.string.pref_key__webdav_username, "");
    }

    public void setWebDavUsername(final String value) {
        setString(R.string.pref_key__webdav_username, value != null ? value.trim() : "");
    }

    /**
     * The WebDAV password is stored encrypted (API 23 and newer), plain in preferences otherwise.
     * It is never part of a settings backup (keys containing "password" are excluded).
     */
    public String getWebDavPassword() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                final char[] key = new PasswordStore(getContext()).loadKey(R.string.pref_key__webdav_password);
                if (key != null && key.length > 0) {
                    return new String(key);
                }
            } catch (Exception ignored) {
            }
        }
        return getString(R.string.pref_key__webdav_password, "");
    }

    /**
     * Store the WebDAV password. It is kept in the encrypted keystore if possible.
     *
     * @return true if the password was stored encrypted, false if it had to be
     * stored as plain text in the preferences
     */
    public boolean setWebDavPassword(final String value) {
        final String password = value != null ? value : "";
        boolean encrypted = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                encrypted = new PasswordStore(getContext()).storeKey(password, R.string.pref_key__webdav_password);
            } catch (Exception ignored) {
            }
        }
        // Always keep a plain-text fallback in the app preferences. On older Android versions
        // the encrypted keystore may fail to load the key back, in which case we fall back to
        // the plain text instead of losing the password completely.
        setString(R.string.pref_key__webdav_password, password);
        return encrypted;
    }

    /**
     * @return true if a WebDAV password is configured
     */
    public boolean isWebDavPasswordSet() {
        return !getWebDavPassword().isEmpty();
    }

    /**
     * @return name of the folder on the remote storage that holds the notebook
     */
    public String getWebDavRemoteDirectory() {
        final String value = getString(R.string.pref_key__webdav_remote_directory, "");
        if (!TextUtils.isEmpty(value)) {
            return value.trim();
        }
        final String name = getNotebookDirectory().getName();
        return TextUtils.isEmpty(name) ? "markor" : name;
    }

    public void setWebDavRemoteDirectory(final String value) {
        setString(R.string.pref_key__webdav_remote_directory, value != null ? value.trim() : "");
    }

    public int getWebDavTimeoutSeconds() {
        // The value is stored as a string by the text preference, but restored
        // backups or older versions may have written a number, so read it
        // independently of the stored type
        return SyncUtil.parseTimeoutSeconds(
                getDefaultPreferences().getAll().get(rstr(R.string.pref_key__webdav_timeout_seconds)), 60);
    }

    public void setWebDavTimeoutSeconds(final int value) {
        // Must be stored as a string: the preference reads it back with
        // getString, writing a number crashed the settings with a
        // ClassCastException
        setString(R.string.pref_key__webdav_timeout_seconds, String.valueOf(value));
    }

    /**
     * Convert a WebDAV timeout that was stored with the wrong type (a number)
     * back to a string. Runs once at app start, before any preference screen
     * can read it with getString and crash.
     */
    public void normalizeWebDavTimeoutType() {
        final Object value = getDefaultPreferences().getAll().get(rstr(R.string.pref_key__webdav_timeout_seconds));
        if (value instanceof Number) {
            setString(R.string.pref_key__webdav_timeout_seconds, String.valueOf(value));
        }
    }

    public boolean isWebDavAllowCleartext() {
        return getBool(R.string.pref_key__webdav_allow_cleartext, false);
    }

    public void setWebDavAllowCleartext(final boolean value) {
        setBool(R.string.pref_key__webdav_allow_cleartext, value);
    }

    public boolean isSyncEnabled() {
        return getBool(R.string.pref_key__sync_enabled, false);
    }

    public void setSyncEnabled(final boolean value) {
        setBool(R.string.pref_key__sync_enabled, value);
    }

    public boolean isSyncAutoEnabled() {
        return getBool(R.string.pref_key__sync_auto, true);
    }

    public void setSyncAutoEnabled(final boolean value) {
        setBool(R.string.pref_key__sync_auto, value);
    }

    public int getSyncIntervalMinutes() {
        return getInt(R.string.pref_key__sync_interval_minutes, 60);
    }

    public void setSyncIntervalMinutes(final int value) {
        setInt(R.string.pref_key__sync_interval_minutes, value);
    }

    public boolean isSyncPropagateDeletions() {
        return getBool(R.string.pref_key__sync_propagate_deletions, true);
    }

    public void setSyncPropagateDeletions(final boolean value) {
        setBool(R.string.pref_key__sync_propagate_deletions, value);
    }

    public SyncOptions.ConflictPolicy getSyncConflictPolicy() {
        final String value = getString(R.string.pref_key__sync_conflict_policy, "keep_both");
        switch (value) {
            case "newest_wins":
                return SyncOptions.ConflictPolicy.NEWEST_WINS;
            default:
                return SyncOptions.ConflictPolicy.KEEP_BOTH;
        }
    }

    public void setSyncConflictPolicy(final SyncOptions.ConflictPolicy policy) {
        final String value;
        switch (policy) {
            case NEWEST_WINS:
                value = "newest_wins";
                break;
            default:
                value = "keep_both";
                break;
        }
        setString(R.string.pref_key__sync_conflict_policy, value);
    }

    public boolean isSyncIncludeHiddenFiles() {
        return getBool(R.string.pref_key__sync_include_hidden_files, false);
    }

    public void setSyncIncludeHiddenFiles(final boolean value) {
        setBool(R.string.pref_key__sync_include_hidden_files, value);
    }

    public int getSyncMaxFileSizeMb() {
        return getInt(R.string.pref_key__sync_max_file_size_mb, 20);
    }

    public void setSyncMaxFileSizeMb(final int value) {
        setInt(R.string.pref_key__sync_max_file_size_mb, value);
    }

    public boolean isSyncSnapshotEnabled() {
        return getBool(R.string.pref_key__sync_snapshot, true);
    }

    public void setSyncSnapshotEnabled(final boolean value) {
        setBool(R.string.pref_key__sync_snapshot, value);
    }

    /**
     * @return a stable id of this device, used to name conflict copies
     */
    public String getSyncDeviceId() {
        String id = getString(R.string.pref_key__sync_device_id, "");
        if (TextUtils.isEmpty(id)) {
            id = java.util.UUID.randomUUID().toString().substring(0, 8);
            setString(R.string.pref_key__sync_device_id, id);
        }
        return id;
    }

    /**
     * @return the name of this device, shown as author of synchronized changes
     */
    public String getSyncDeviceName() {
        String name = getString(R.string.pref_key__sync_device_name, "");
        if (TextUtils.isEmpty(name)) {
            name = Build.MODEL != null ? Build.MODEL.trim() : "";
            if (TextUtils.isEmpty(name)) {
                name = "device";
            }
        }
        return name;
    }

    public void setSyncDeviceName(final String value) {
        setString(R.string.pref_key__sync_device_name, value != null ? value.trim() : "");
    }

    /**
     * @return how many old versions are kept per file in the local history
     */
    public int getSyncHistoryVersions() {
        return getInt(R.string.pref_key__sync_history_versions, SyncHistory.DEFAULT_MAX_VERSIONS_PER_FILE);
    }

    public void setSyncHistoryVersions(final int value) {
        setInt(R.string.pref_key__sync_history_versions, value);
    }

    /**
     * @return where backups are written to and restored from
     */
    public String getBackupTarget() {
        return getString(R.string.pref_key__backup_target, "local");
    }

    public void setBackupTarget(final String value) {
        setString(R.string.pref_key__backup_target, value != null ? value : "local");
    }

    /**
     * @return folder on the remote storage that holds the backup files
     */
    public String getWebDavBackupFolder() {
        final String value = getString(R.string.pref_key__webdav_backup_folder, "");
        return TextUtils.isEmpty(value) ? "markor-backups" : value.trim();
    }

    public void setWebDavBackupFolder(final String value) {
        setString(R.string.pref_key__webdav_backup_folder, value != null ? value.trim() : "");
    }

    public boolean isBackupIncludeNotebook() {
        return getBool(R.string.pref_key__backup_include_notebook, true);
    }

    public void setBackupIncludeNotebook(final boolean value) {
        setBool(R.string.pref_key__backup_include_notebook, value);
    }
}
