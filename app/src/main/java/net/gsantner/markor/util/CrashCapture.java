/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/horatiomei/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.util;

import android.content.Context;

import net.gsantner.markor.sync.SyncLog;
import net.gsantner.markor.sync.SyncUtil;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Captures uncaught exceptions so that they can be inspected later. The stack trace
 * of the last crash is written to the internal app storage next to the synchronization
 * log and is shown in the synchronization log window.
 */
public final class CrashCapture {
    public static final String CRASH_FILE = "crash.txt";

    private CrashCapture() {
    }

    /**
     * Install the handler. The previous handler (if any) is still called afterwards,
     * so the normal crash behavior of Android is kept.
     */
    public static void install(final Context context) {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        if (previous instanceof Handler) {
            return;
        }
        Thread.setDefaultUncaughtExceptionHandler(new Handler(context.getApplicationContext(), previous));
    }

    /**
     * @return the file with the stack trace of the last crash, or null if there was no crash yet
     */
    public static File crashFile(final Context context) {
        final File file = new File(SyncLog.directoryFor(context), CRASH_FILE);
        return file.isFile() ? file : null;
    }

    private static final class Handler implements Thread.UncaughtExceptionHandler {
        private final Context _context;
        private final Thread.UncaughtExceptionHandler _previous;

        Handler(final Context context, final Thread.UncaughtExceptionHandler previous) {
            _context = context;
            _previous = previous;
        }

        @Override
        public void uncaughtException(final Thread thread, final Throwable throwable) {
            try {
                write(thread, throwable);
            } catch (Throwable ignored) {
            }
            if (_previous != null) {
                _previous.uncaughtException(thread, throwable);
            }
        }

        private void write(final Thread thread, final Throwable throwable) throws Exception {
            final StringWriter text = new StringWriter();
            text.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
            text.append("  thread=").append(thread.getName()).append("\n");
            throwable.printStackTrace(new PrintWriter(text));
            final File file = new File(SyncLog.directoryFor(_context), CRASH_FILE);
            file.getParentFile().mkdirs();
            SyncUtil.writeFile(file, text.toString().getBytes("UTF-8"));
        }
    }
}
