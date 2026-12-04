/**
 * Recently Played feature, the main screen: the now-playing panel and the list of the five most
 * recent plays, each with a view controller and a ViewModel.
 *
 * <p>The now-playing panel belongs here because it falls back to the latest play from the list when
 * nothing is live. Controllers stay thin and bind to the ViewModels; the ViewModels call core use
 * cases.
 */
package com.sonorune.app.ui.recentlyplayed;
