/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.sync;

import java.util.ArrayList;
import java.util.List;

/**
 * Result of the difference calculation of a synchronization run
 */
public class SyncPlan {
    public final List<SyncAction> actions = new ArrayList<>();

    public void add(final SyncAction action) {
        actions.add(action);
    }

    public List<SyncAction> ofType(final SyncAction.Type type) {
        final List<SyncAction> ret = new ArrayList<>();
        for (final SyncAction action : actions) {
            if (action.type == type) {
                ret.add(action);
            }
        }
        return ret;
    }

    public int count(final SyncAction.Type type) {
        return ofType(type).size();
    }

    public boolean hasConflicts() {
        return count(SyncAction.Type.CONFLICT) > 0;
    }
}
