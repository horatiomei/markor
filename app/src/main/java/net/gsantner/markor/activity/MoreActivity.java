/*#######################################################
 *
 *   Markor sync - part of a fork of https://github.com/gsantner/markor
 *   License of this file: Apache 2.0
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
#########################################################*/
package net.gsantner.markor.activity;

import android.os.Bundle;

import androidx.appcompat.widget.Toolbar;

import net.gsantner.markor.R;

/**
 * Hosts the {@link MoreFragment} (links to information, licenses, project pages, ...).
 * <p>
 * It used to be the rightmost tab of the main screen. To keep the main screen
 * free of unnecessary elements it is now opened from the file browser tab's menu.
 */
public class MoreActivity extends MarkorBaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.more__activity);

        final Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setTitle(R.string.more);
        toolbar.setNavigationIcon(getResources().getDrawable(R.drawable.ic_arrow_back_white_24dp));
        toolbar.setNavigationOnClickListener(view -> onBackPressed());

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.more__activity__fragment_placeholder, MoreFragment.newInstance(), MoreFragment.FRAGMENT_TAG)
                    .commit();
        }
    }
}
