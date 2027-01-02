package com.wardrobapp.app

import android.content.ActivityNotFoundException
import android.util.Log
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.canhub.cropper.CropImageContract
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.wardrobapp.data.backupFilename
import com.wardrobapp.domain.PhantomGarment
import com.wardrobapp.presentation.WORN_LOOK_ID
import com.wardrobapp.presentation.AppDestination
import com.wardrobapp.presentation.BULK_ADD_MINIMUM
import com.wardrobapp.presentation.BulkAddState
import com.wardrobapp.presentation.FirstStep
import com.wardrobapp.presentation.GarmentFormScreenModel
import com.wardrobapp.presentation.OnboardingStep
import com.wardrobapp.presentation.showsTasteTraining
import com.wardrobapp.presentation.SettingsScreenState
import com.wardrobapp.presentation.StyleModelState
import com.wardrobapp.presentation.ThemeChoice
import com.wardrobapp.presentation.WardrobeLink
import com.wardrobapp.presentation.WardrobeQuery
import com.wardrobapp.presentation.firstStepsFor
import com.wardrobapp.presentation.languageChoiceFor
import com.wardrobapp.presentation.languageTag
import com.wardrobapp.presentation.next
import com.wardrobapp.presentation.previous
import com.wardrobapp.presentation.usesDarkColors
import com.wardrobapp.ui.AppVersion
import com.wardrobapp.ui.BulkAddScreen
import com.wardrobapp.ui.GarmentDetailScreen
import com.wardrobapp.ui.GarmentBatch
import com.wardrobapp.ui.GarmentFormScreen
import com.wardrobapp.ui.HOME
import com.wardrobapp.ui.HomeScreen
import com.wardrobapp.ui.LocalNavAnimatedVisibilityScope
import com.wardrobapp.ui.LocalSharedTransitionScope
import com.wardrobapp.ui.OUTFITS
import com.wardrobapp.ui.OnboardingScreen
import com.wardrobapp.ui.OutfitDetailScreen
import com.wardrobapp.ui.OutfitEditScreen
import com.wardrobapp.ui.InspirationScreen
import com.wardrobapp.ui.ShoppingCheckScreen
import com.wardrobapp.ui.LookScreen
import com.wardrobapp.ui.OutfitsScreen
import com.wardrobapp.ui.PhoneSyncSection
import com.wardrobapp.ui.RestoreDialog
import com.wardrobapp.ui.SETTINGS
import com.wardrobapp.ui.TasteTrainingScreen
import com.wardrobapp.ui.TodaySection
import com.wardrobapp.ui.UndoSnackbar
import com.wardrobapp.ui.STATISTICS
import com.wardrobapp.ui.SettingsScreen
import com.wardrobapp.ui.StatisticsScreen
import com.wardrobapp.ui.StyleModelLooksNotice
import com.wardrobapp.ui.StyleModelSection
import com.wardrobapp.ui.TABS
import com.wardrobapp.ui.WARDROBE
import com.wardrobapp.ui.WardrobappTheme
import com.wardrobapp.ui.WardrobeBottomBar
import com.wardrobapp.ui.WardrobeScreen
import com.wardrobapp.ui.WhatsNewDialog
import com.wardrobapp.ui.springGentle
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.launch

/**
 * The one activity.
 *
 * An AppCompatActivity rather than a ComponentActivity for exactly one reason:
 * `AppCompatDelegate.setApplicationLocales` is how the language choice reaches
 * Android 12 and lower, and Google's own note is that with Compose it does not
 * work otherwise. Nothing else here uses AppCompat -- there is no action bar and
 * no AppCompat view in the tree.
 */
class MainActivity : AppCompatActivity() {

    /**
     * An address something outside the app asked it to import.
     *
     * Held here rather than in a ViewModel because it arrives as an intent, which
     * is the activity's business, and it is consumed by the garment form -- which
     * may not exist yet when it arrives.
     */
    private val pendingLink = mutableStateOf<String?>(null)

    /**
     * A pairing link the app was opened with -- the browser's QR code, read
     * by the phone's camera app rather than by Settings -- waiting for the
     * Home Assistant section to fill its form in with. Held here for the
     * reason [pendingLink] is: it arrives as an intent, before the section it
     * is for exists. Only filled in, never connected; see PairingLink.kt.
     */
    private val pendingPairing = mutableStateOf<String?>(null)

    /**
     * A scan asked for from the welcome screen that could not start, because
     * there is no scanner on this phone: carried to Settings, whose Home
     * Assistant section is where that is said, beside the form it can be
     * typed into instead. The section's own Scan button says it in place;
     * the welcome screen has no section to say it in.
     */
    private val pendingScanFailure = mutableStateOf(false)

    /**
     * Sync with Home Assistant, if paired, each time the app comes to the
     * front: the moment somebody is about to look at their wardrobe is the
     * moment it should be up to date. PhoneSync skips the times there is no
     * point -- a second start within a couple of minutes, which is what coming
     * back from the camera or the crop screen is -- so this can ask every time.
     *
     * Metered unless Android says otherwise: not knowing which network this is
     * should not be read as permission to use somebody's data plan.
     */
    override fun onStart() {
        super.onStart()
        val metered = getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true
        AppContainer.get(applicationContext).syncOnOpen(metered)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = AppContainer.get(applicationContext)

        // What this build owes the photos already here; a no-op once done.
        container.frameCutoutsOnce()

        // Read before the first composition, not from within it: the colours have
        // to be right on the first frame, and a choice arriving afterwards is a
        // visible repaint of the whole app.
        val appearance = ThemePreference(this)

        // And for the same reason, one step further: this decides which screen the
        // app opens on. A read that arrived after the first composition would show
        // Home and then replace it with a welcome screen.
        //
        // Read once into a local rather than consulted from the graph, because the
        // flow writes the flag as it finishes -- and a start destination that
        // changed under a live NavHost would rebuild the graph out from under it.
        val onboarding = OnboardingPreference(this)
        val opensOnOnboarding = !onboarding.seen

        // An address handed over from outside: a `wardrobapp://` link, or text
        // shared from a browser. A field rather than a local, because a second
        // link can arrive through onNewIntent while the app is already open.
        //
        // Both only on a fresh start. A rotation, a theme change or a language
        // change creates the activity again with the same intent, and offering
        // the link again would ask about a page already imported or dismissed,
        // and fill the pairing form back in over whatever was typed since.
        if (savedInstanceState == null) {
            pendingLink.value = importUrlFrom(intent)
            pendingPairing.value = pairingLinkFrom(intent)
        }

        setContent {
            // The one piece of app state held here rather than in a ViewModel.
            // It has to wrap the theme, and the theme wraps every screen -- so
            // there is nothing below it for a model to belong to.
            var theme by remember { mutableStateOf(appearance.choice) }

            WardrobappTheme(theme) {
                // The status and navigation bar icons, which are drawn by the
                // system and so are not covered by the colour scheme above.
                // `enableEdgeToEdge()` decides their appearance from the device's
                // dark mode setting, which is the wrong answer as soon as this app
                // is told to override it: dark icons on a dark app, unreadable.
                SystemBarIcons(dark = theme.usesDarkColors(isSystemInDarkTheme()))

                val navigator = rememberNavController()
                val entry by navigator.currentBackStackEntryAsState()
                val route = entry?.destination?.route

                // What the wardrobe should be showing when something else opens it:
                // a category tapped in the statistics chart, or the archived count
                // on the home screen. Held here rather than put in the route,
                // because the route is what the bottom bar matches the selected tab
                // on -- "wardrobe?category=tops" is a different string, and the bar
                // would go blank on arrival. Consumed once, by the wardrobe.
                var arrival by remember { mutableStateOf<WardrobeQuery?>(null) }

                fun openWardrobe(query: WardrobeQuery?) {
                    arrival = query
                    navigator.switchTo(WARDROBE)
                }

                // The garment the outfits tab should build around when something
                // else sends you there. Beside the navigator for the same reason
                // the wardrobe's arrival is: the bottom bar matches the selected
                // tab on the route, so the id cannot travel as part of one.
                var outfitSeed by remember { mutableStateOf<String?>(null) }

                fun buildOutfitAround(garmentId: String) {
                    outfitSeed = garmentId
                    navigator.switchTo(OUTFITS)
                }

                Scaffold(
                    // Lift the whole app above the keyboard.
                    //
                    // `adjustResize` in the manifest used to be enough, but it
                    // resizes the *window*, and `enableEdgeToEdge` above tells the
                    // window manager this app draws behind the system bars -- so
                    // the window no longer shrinks and the keyboard covers whatever
                    // was at the bottom of the screen, which on the form is the
                    // field being typed into.
                    //
                    // Here rather than on each screen: every screen is composed
                    // inside this one, so one padding lifts all of them, and a
                    // screen that grows a text field later cannot forget to do it.
                    // Applying the inset also *consumes* it, which is what stops
                    // the navigation bar below from adding its own padding on top --
                    // that would leave a bar-shaped gap between the keyboard and
                    // the content. The system bars get the same treatment where
                    // the `insets` this Scaffold hands out are applied, below.
                    modifier = Modifier.imePadding(),
                    // Only on the top-level destinations: a garment's detail is
                    // somewhere you came *from* one of them, so the bar would
                    // offer to take you sideways out of it.
                    bottomBar = {
                        if (TABS.any { it.route == route }) {
                            WardrobeBottomBar(route) { navigator.switchTo(it) }
                        }
                    },
                    // The undo line, above the bar and over whichever screen is
                    // up: the one that deleted has usually closed by now.
                    snackbarHost = {
                        val offer by container.undo.offer.collectAsStateWithLifecycle()
                        UndoSnackbar(offer = offer, onUndo = container.undo::onUndo)
                    },
                ) { insets ->
                    // Asked once per launch, above every screen, because a newer
                    // build is not about the screen you happen to be on. The model
                    // does the asking when it is created; until it has an answer
                    // this composes nothing.
                    val updates: UpdateViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                UpdateViewModel(
                                    updates = AndroidAppUpdates(applicationContext),
                                    skipped = SkippedUpdate(applicationContext),
                                    installedVersionCode = appVersion().code,
                                    whatsNewRecord = WhatsNewRecord(applicationContext),
                                    freshInstall = neverUpdated(),
                                )
                            }
                        },
                    )
                    val updateState by updates.state.collectAsStateWithLifecycle()

                    // What this build changed first, and only then an offer of the
                    // next one: the first is about what somebody already has.
                    val whatsNew = updateState.whatsNew
                    if (whatsNew != null) {
                        WhatsNewDialog(
                            notes = whatsNew,
                            onShow = { destination ->
                                updates.onWhatsNewSeen()
                                navigator.open(destination)
                            },
                            onDismiss = updates::onWhatsNewSeen,
                        )
                    } else {
                        UpdateNotice(
                            state = updateState,
                            onInstall = updates::onInstallRequested,
                            onSkip = updates::onSkipRequested,
                            onDismiss = updates::onDismissed,
                            onFailureDismissed = updates::onFailureDismissed,
                        )
                    }

                    // Routed once, when it arrives. Not consumed here -- the form
                    // is what asks about it, and it has to exist first.
                    LaunchedEffect(pendingLink.value) {
                        // Single top: a link tapped while the form is already open
                        // should not stack a second copy of it.
                        if (pendingLink.value != null) {
                            navigator.navigate(GARMENT_ADD) { launchSingleTop = true }
                        }
                    }

                    // And a pairing link to Settings, where the Home Assistant
                    // section takes it. As a tab, the way the bottom bar goes there.
                    //
                    // From the welcome screen too -- a scan asked for there, or a
                    // camera app opening the link on a phone that has never been
                    // past it -- in which case the flow is over: the person has
                    // chosen a way in, as "Restore a backup" is one, and the
                    // welcome screen is replaced by Home underneath Settings
                    // the way "Start fresh" would have replaced it, so back and
                    // the bottom bar find what they expect.
                    LaunchedEffect(pendingPairing.value, pendingScanFailure.value) {
                        if (pendingPairing.value == null && !pendingScanFailure.value) return@LaunchedEffect
                        if (navigator.currentBackStackEntry?.destination?.route == ONBOARDING) {
                            onboarding.seen = true
                            navigator.navigate(HOME) { popUpTo(ONBOARDING) { inclusive = true } }
                        }
                        navigator.switchTo(SETTINGS)
                    }

                    @OptIn(ExperimentalSharedTransitionApi::class)
                    SharedTransitionLayout {
                        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                            NavHost(
                                navController = navigator,
                                startDestination = if (opensOnOnboarding) ONBOARDING else HOME,
                                // Padded by what this Scaffold found: the bottom bar's
                                // height on a tab, the system's navigation-bar inset
                                // everywhere else, and the status bar at the top.
                                //
                                // And *consumed*, which `padding` alone does not do.
                                // Every screen below has a Scaffold of its own, with
                                // the default content insets, and a Scaffold asks the
                                // window for the system bars unless an ancestor says
                                // it has already dealt with them. Without this line
                                // each one dealt with them again: a band of its own
                                // background, the height of the gesture area, between
                                // the list and the bottom bar, and the status bar's
                                // height a second time under every TopAppBar. The
                                // band was there from the start and only became
                                // visible when a phone's gesture inset grew tall
                                // enough to notice.
                                modifier = Modifier.padding(insets).consumeWindowInsets(insets),
                            ) {
                                // Before Home, and only on a first launch. The bottom bar
                                // does not appear here and needs no telling: `TABS` does
                                // not carry this route.
                                composable(ONBOARDING) {
                                    Onboarding(
                                        container = container,
                                        onboarding = onboarding,
                                        theme = theme,
                                        onThemeSelected = { choice ->
                                            // The same pair Settings writes, and for the
                                            // same reason: the preference is what the next
                                            // launch reads, the state is what this
                                            // composition draws from.
                                            appearance.choice = choice
                                            theme = choice
                                        },
                                        onFinished = {
                                            // Replaced rather than pushed: back from Home
                                            // should leave the app, not re-open a flow that
                                            // has just been agreed to.
                                            navigator.navigate(HOME) {
                                                popUpTo(ONBOARDING) { inclusive = true }
                                            }
                                        },
                                    )
                                }

                                composable(HOME) {
                                    Home(
                                        container = container,
                                        onboarding = onboarding,
                                        onAddRequested = { navigator.navigate(GARMENT_ADD) },
                                        onBulkAddRequested = { navigator.navigate(GARMENT_BULK_ADD) },
                                        onTrainRequested = { navigator.navigate(TASTE_TRAINING) },
                                        // The plain wardrobe for what is in use, and the
                                        // archived garments alone for the number that
                                        // counts exactly those.
                                        onWardrobeRequested = { openWardrobe(WardrobeQuery.showing(null)) },
                                        onArchivedRequested = {
                                            openWardrobe(WardrobeQuery.showing(WardrobeLink.Archived))
                                        },
                                        // Tabs are switched to, not pushed: pushing one
                                        // would stack a second copy of a screen the bar
                                        // is already showing as selected.
                                        onOutfitsRequested = { navigator.switchTo(OUTFITS) },
                                        onStatisticsRequested = { navigator.switchTo(STATISTICS) },
                                        onSettingsRequested = { navigator.switchTo(SETTINGS) },
                                        onGarmentOpened = { navigator.openGarment(it) },
                                    )
                                }

                                composable(WARDROBE) {
                                    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                        Wardrobe(
                                            container = container,
                                            arrival = arrival,
                                            onArrivalApplied = { arrival = null },
                                            onGarmentOpened = { navigator.openGarment(it) },
                                            onAddRequested = { navigator.navigate(GARMENT_ADD) },
                                            onBulkAddRequested = { navigator.navigate(GARMENT_BULK_ADD) },
                                        )
                                    }
                                }

                        composable(SETTINGS) {
                            Settings(
                                container = container,
                                navigator = navigator,
                                theme = theme,
                                onThemeSelected = { choice ->
                                    // Stored and applied. Both, because the
                                    // preference is what the next launch reads and
                                    // the state is what this composition draws
                                    // from -- and unlike the language, nothing
                                    // recreates the activity to bridge them.
                                    appearance.choice = choice
                                    theme = choice
                                },
                            )
                        }

                        composable(OUTFITS) {
                            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                Outfits(
                                    seedGarmentId = outfitSeed,
                                    onSeedApplied = { outfitSeed = null },
                                    container = container,
                                    onGarmentOpened = { navigator.openGarment(it) },
                                    onOutfitOpened = { navigator.navigate("$OUTFIT/${Uri.encode(it)}") },
                                    onBuildRequested = { navigator.navigate(OUTFIT_BUILD) },
                                    onTrainRequested = { navigator.navigate(TASTE_TRAINING) },
                                    onInspirationRequested = { navigator.navigate(INSPIRATION) },
                                    onWornPhotoStored = { navigator.navigate("$WORN/${Uri.encode(it)}") },
                                )
                            }
                        }

                        composable("$OUTFIT/{$OUTFIT_ID}") { backStackEntry ->
                            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                OutfitDetail(
                                    container = container,
                                    outfitId = backStackEntry.arguments?.getString(OUTFIT_ID).orEmpty(),
                                    navigator = navigator,
                                )
                            }
                        }

                        composable(STATISTICS) {
                            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                Statistics(
                                    container = container,
                                    // The gap closes into an add. Encoded because a
                                    // colour is a hex and `#` ends a URL otherwise --
                                    // the form would open on the right type in the
                                    // wrong colour, which is the kind of wrong that
                                    // looks like a bad recommendation.
                                    onGapAddRequested = { wanted -> navigator.openAddFor(wanted) },
                                    // A number counted here, shown as the garments
                                    // behind it. What each link means is
                                    // `WardrobeQuery.showing`'s business.
                                    onLinkRequested = { openWardrobe(WardrobeQuery.showing(it)) },
                                    onGarmentOpened = { navigator.openGarment(it) },
                                    onShoppingCheckRequested = { navigator.navigate(SHOPPING_CHECK) },
                                )
                            }
                        }

                        composable(
                            route = "$GARMENT_ADD?$WANTED_CATEGORY={$WANTED_CATEGORY}" +
                                "&$WANTED_TYPE={$WANTED_TYPE}&$WANTED_COLOUR={$WANTED_COLOUR}",
                            arguments = listOf(
                                navArgument(WANTED_CATEGORY) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(WANTED_TYPE) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument(WANTED_COLOUR) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                            ),
                        ) { backStackEntry ->
                            val arguments = backStackEntry.arguments

                            GarmentForm(
                                container = container,
                                garmentId = null,
                                navigator = navigator,
                                // Only a category makes a prefill: the type and the
                                // colour are both optional on a garment, and a
                                // category is the one field the form cannot start
                                // without. Absent, this is the empty form it has
                                // always been.
                                wanted = arguments?.getString(WANTED_CATEGORY)?.let { category ->
                                    PhantomGarment(
                                        category = category,
                                        subcategory = arguments.getString(WANTED_TYPE),
                                        colorPrimary = arguments.getString(WANTED_COLOUR).orEmpty(),
                                    )
                                },
                                // Taken rather than read: an address is offered
                                // once, and a second visit to this screen should
                                // not re-open the confirmation for a link that has
                                // already been answered.
                                sharedLink = pendingLink,
                            )
                        }

                        composable(GARMENT_BULK_ADD) {
                            BulkAdd(
                                container = container,
                                onboarding = onboarding,
                                navigator = navigator,
                            )
                        }

                        composable(OUTFIT_BUILD) {
                            OutfitEdit(container = container, outfitId = null, navigator = navigator)
                        }

                        composable(TASTE_TRAINING) {
                            TasteTraining(container = container, navigator = navigator)
                        }

                        composable(INSPIRATION) {
                            Inspiration(container = container, navigator = navigator)
                        }

                        composable("$LOOK/{$LOOK_ID}") { backStackEntry ->
                            Look(
                                container = container,
                                lookId = backStackEntry.arguments?.getString(LOOK_ID).orEmpty(),
                                navigator = navigator,
                            )
                        }

                        composable(SHOPPING_CHECK) {
                            ShoppingCheck(container = container, navigator = navigator)
                        }

                        composable("$WORN/{$WORN_PHOTO}") { backStackEntry ->
                            Look(
                                container = container,
                                lookId = WORN_LOOK_ID,
                                navigator = navigator,
                                wornPhoto = backStackEntry.arguments?.getString(WORN_PHOTO).orEmpty(),
                            )
                        }

                        composable("$OUTFIT_EDIT/{$OUTFIT_ID}") { backStackEntry ->
                            OutfitEdit(
                                container = container,
                                outfitId = backStackEntry.arguments?.getString(OUTFIT_ID).orEmpty(),
                                navigator = navigator,
                            )
                        }

                        composable("$GARMENT_EDIT/{$GARMENT_ID}") { backStackEntry ->
                            GarmentForm(
                                container = container,
                                garmentId = backStackEntry.arguments?.getString(GARMENT_ID).orEmpty(),
                                navigator = navigator,
                            )
                        }

                        composable(
                            "$GARMENT/{$GARMENT_ID}",
                            // A garment opens with a true shared element transition: the photo
                            // smoothly expands and translates from its exact position in the
                            // wardrobe cell to the hero frame at the top of the detail screen.
                            // The non-shared screen contents gently fade in/out on the same spring.
                            enterTransition = { fadeIn(springGentle()) },
                            exitTransition = { fadeOut(springGentle()) },
                            popExitTransition = { fadeOut(springGentle()) },
                            popEnterTransition = { fadeIn(springGentle()) },
                        ) { backStackEntry ->
                            // Absent only if a route were built wrong, which the
                            // call sites rule out -- but a crash on a malformed
                            // link is not the answer either, so the detail model
                            // reports it as a garment that is not there.
                            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                GarmentDetail(
                                    container = container,
                                    garmentId = backStackEntry.arguments?.getString(GARMENT_ID).orEmpty(),
                                    navigator = navigator,
                                    onBuildOutfit = { buildOutfitAround(it) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
    }

    /**
     * The three screens before Home, on a first launch only.
     *
     * The restore is here rather than behind a screen of ours because a backup is
     * the *other* way in, not a feature to explain: the picker opens on the tap,
     * and the four dialogs that follow are Settings' own -- same preview, same
     * confirmation, same sentence about what a restore replaces.
     */
    @Composable
    private fun Onboarding(
        container: AppContainer,
        onboarding: OnboardingPreference,
        theme: ThemeChoice,
        onThemeSelected: (ThemeChoice) -> Unit,
        onFinished: () -> Unit,
    ) {
        // Saved rather than remembered: a language tap recreates the activity on
        // Android 12 and lower, and coming back to screen one from screen three
        // would read as the app having restarted itself.
        var step by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME) }

        /**
         * Mark the flow run and leave.
         *
         * Both, always: without the flag the flow comes back on the next launch,
         * and without the navigation it stays on screen. This is what "Not now",
         * back on the first screen, and a finished restore all do.
         */
        fun leave() {
            onboarding.seen = true
            onFinished()
        }

        // The restore's own state machine, which is Settings': this screen holds a
        // model for it rather than reimplementing four dialogs and a preview.
        val restoring: SettingsViewModel = viewModel(
            factory = viewModelFactory { initializer { SettingsViewModel(container) } }
        )
        val restoreState by restoring.state.collectAsStateWithLifecycle()

        // The same picker Settings launches, with the same reason for accepting
        // every type: providers disagree about what a .zip is, and filtering would
        // hide somebody's own backup from them.
        val opener = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri == null) {
                restoring.onRestoreDismissed()
            } else {
                restoring.onArchivePicked {
                    contentResolver.openInputStream(uri)
                        ?: throw FileNotFoundException(
                            getString(R.string.error_file_unreadable)
                        )
                }
            }
        }

        // A wardrobe that arrived whole has no first steps to take, and nothing
        // left to be told about adding one. So a successful restore ends the flow
        // outright -- and it is the one thing that dismisses the card before it
        // has ever been seen. Written as soon as the restore lands rather than on
        // the way out, because being killed between the two would leave a restored
        // wardrobe with an empty checklist on top of it.
        val restoreSucceeded = restoreState.restore is SettingsScreenState.Restore.Done
        LaunchedEffect(restoreSucceeded) {
            if (restoreSucceeded) onboarding.firstStepsDismissed = true
        }

        restoreState.restore?.let { restore ->
            RestoreDialog(
                restore = restore,
                onConfirm = { opener.launch(arrayOf("*/*")) },
                onConfirmRestore = { withSettings -> restoring.onRestoreConfirmed(withSettings) },
                onDismiss = {
                    // Reading the report is what ends the flow, rather than the
                    // restore finishing behind a dialog nobody has answered. A
                    // failure dismisses back to the welcome screen, which is where
                    // "start fresh" still is.
                    val restored = restore is SettingsScreenState.Restore.Done
                    restoring.onRestoreDismissed()
                    if (restored) leave()
                },
            )
        }

        // Back is the flow's own, because the flow is one destination: on screen
        // two or three it steps back, and on screen one it does what "Not now"
        // does. Without this, back on screen three would leave the app.
        BackHandler {
            val back = step.previous
            if (back == null) leave() else step = back
        }

        OnboardingScreen(
            step = step,
            theme = theme,
            onThemeSelected = onThemeSelected,
            // Read from AppCompat rather than held here, so this picker cannot
            // disagree with Android's own per-app language screen. Same as
            // Settings.
            language = languageChoiceFor(
                AppCompatDelegate.getApplicationLocales().toLanguageTags()
            ),
            onLanguageSelected = { choice ->
                AppCompatDelegate.setApplicationLocales(
                    choice.languageTag
                        ?.let { LocaleListCompat.forLanguageTags(it) }
                        ?: LocaleListCompat.getEmptyLocaleList()
                )
            },
            onContinue = {
                // Marked seen on the way *in* rather than only at the end. Tapping
                // "Start fresh" is agreeing to the app, and somebody whose phone
                // reclaims the process on screen two should not be handed the
                // welcome screen again the next time they open it.
                onboarding.seen = true

                val forward = step.next
                if (forward == null) onFinished() else step = forward
            },
            onSkip = { leave() },
            onRestoreRequested = { opener.launch(arrayOf("*/*")) },
            // What the scanner reads goes the way a link from the camera app
            // goes: to Settings, which takes the welcome screen down on the
            // way (see the effect on pendingPairing). Nothing read -- a scan
            // that returned no text -- still goes, as the empty string, so the
            // section can say it was not a pairing code rather than nothing
            // happening at all.
            onPairRequested = {
                scanPairingCode(
                    onLink = { link -> pendingPairing.value = link ?: "" },
                    onUnavailable = { pendingScanFailure.value = true },
                )
            },
        )
    }

    @Composable
    private fun Home(
        container: AppContainer,
        onboarding: OnboardingPreference,
        onAddRequested: () -> Unit,
        onBulkAddRequested: () -> Unit,
        onTrainRequested: () -> Unit,
        onWardrobeRequested: () -> Unit,
        onArchivedRequested: () -> Unit,
        onOutfitsRequested: () -> Unit,
        onStatisticsRequested: () -> Unit,
        onSettingsRequested: () -> Unit,
        onGarmentOpened: (String) -> Unit,
    ) {
        val model: HomeViewModel = viewModel(
            factory = viewModelFactory { initializer { HomeViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()

        // The stored half of the card, re-read whenever this screen comes back to
        // the front -- beside the counts, and for the same reason: the bulk-add
        // flag is written by another screen, and a row that only ticked after a
        // restart would look like the tap had done nothing.
        var flags by remember { mutableStateOf(onboarding.firstStepFlags()) }

        RefreshOnReturn {
            model.refresh()
            flags = onboarding.firstStepFlags()
        }

        // A count that is not known yet is passed as absent rather than as zero.
        // Zero is a real answer -- "you have added nothing" -- and a read that has
        // not finished or has failed is not it.
        val known = !state.loading && state.error == null
        val steps = firstStepsFor(
            dismissed = flags.dismissed,
            garments = state.items.takeIf { known },
            bulkAddUsed = flags.bulkAddUsed,
            ratedOutfits = state.rated.takeIf { known },
        )

        // Once every job is done there is nothing to come back for, so the card is
        // written off for good rather than recomputed on every visit. It also means
        // a later read that fails cannot bring it back with its rows un-ticked.
        LaunchedEffect(steps.isComplete) {
            if (steps.isComplete && !flags.dismissed) {
                onboarding.firstStepsDismissed = true
                flags = flags.copy(dismissed = true)
            }
        }

        HomeScreen(
            state = state,
            firstSteps = steps.takeIf { it.isVisible },
            onFirstStepsDismissed = {
                onboarding.firstStepsDismissed = true
                flags = flags.copy(dismissed = true)
            },
            // Where each row goes. Held here rather than in the card, because a
            // route is the activity's business -- the card knows which job it is.
            onFirstStep = { step ->
                when (step) {
                    FirstStep.GARMENT -> onAddRequested()
                    FirstStep.BULK_ADD -> onBulkAddRequested()
                    // Training rather than the outfits tab: the row asks for a
                    // rating, and a session is ten of them with nothing else
                    // in the way.
                    FirstStep.RATE -> onTrainRequested()
                }
            },
            onAddRequested = onAddRequested,
            onWardrobeRequested = onWardrobeRequested,
            onArchivedRequested = onArchivedRequested,
            onOutfitsRequested = onOutfitsRequested,
            onStatisticsRequested = onStatisticsRequested,
            onSettingsRequested = onSettingsRequested,
            onRetry = model::refresh,
            // Offered only once the card above has gone, and only until a
            // round's worth of ratings exists; see showsTasteTraining.
            trainingOffered = showsTasteTraining(
                firstStepsVisible = steps.isVisible,
                garments = state.items.takeIf { known },
                rated = state.rated.takeIf { known },
            ),
            onTrainRequested = onTrainRequested,
            today = {
                val today = model.today
                val ideas by today.ideas.state.collectAsStateWithLifecycle()

                TodaySection(
                    state = ideas,
                    onTemperatureTapped = today::onTemperatureTapped,
                    onRainTapped = today::onRainTapped,
                    onOutfitsRequested = onOutfitsRequested,
                    onSave = today.ideas::onSaveRequested,
                    onRate = today.ideas::onRated,
                    onSwap = today.ideas::onSwapRequested,
                    onKeep = today.ideas::onKeepRequested,
                    onKeepDismissed = today.ideas::onKeepDismissed,
                    onGarmentOpened = onGarmentOpened,
                )
            },
        )
    }

    /**
     * A training session. Back and Done both leave: the session has already
     * recorded each rating as it was given, so there is nothing to finish.
     */
    @Composable
    private fun TasteTraining(container: AppContainer, navigator: NavHostController) {
        val model: TasteTrainingViewModel = viewModel(
            factory = viewModelFactory { initializer { TasteTrainingViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()

        TasteTrainingScreen(
            state = state,
            onBack = { navigator.popBackStack() },
            onRate = model::onRated,
            onSkip = model::onSkipped,
            onSave = model::onSaveRequested,
            onKeepGoing = model::onKeepGoing,
            onDone = { navigator.popBackStack() },
            onRetry = model::onRetry,
            onGarmentOpened = { navigator.openGarment(it) },
        )
    }

    /**
     * The looks a reader likes; see InspirationViewModel for what the phone
     * does with them. The photo comes through the gallery picker and is
     * stored as a garment's would be, uncropped: a look is a whole outfit,
     * and the model reads the whole picture.
     */
    @Composable
    private fun Inspiration(container: AppContainer, navigator: NavHostController) {
        val model: InspirationViewModel = viewModel(
            factory = viewModelFactory { initializer { InspirationViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()
        val styleModel = rememberStyleModelState(container)
        val scope = rememberCoroutineScope()
        val work = remember(container) { PhonePhotoWork(container) }

        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri == null) {
                model.onAddAbandoned()
            } else {
                scope.launch {
                    runCatching { work.store(uri) }
                        .onSuccess { model.onPhotoStored(it) }
                        .onFailure { model.onAddAbandoned(it.message) }
                }
            }
        }

        InspirationScreen(
            state = state,
            onBack = { navigator.popBackStack() },
            // Always, on the phone: the look's screen says whether Gemini Nano
            // can take it apart and offers the download when it cannot yet. A
            // look that silently did nothing when tapped was the first report.
            onOpen = { id -> navigator.navigate("$LOOK/${Uri.encode(id)}") },
            onAddRequested = {
                model.onAddStarted()
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onRemove = model::onDeleteRequested,
            onRetry = model::refresh,
            // Said on this screen, where somebody is about to save looks,
            // whenever those looks would otherwise quietly do nothing.
            modelNotice = styleModel.takeIf { it.showsOnLooks }?.let { offered ->
                {
                    StyleModelLooksNotice(
                        state = offered,
                        onDownload = container.styleModel::start,
                        onCancel = container.styleModel::cancel,
                        onRemove = container.styleModel::remove,
                    )
                }
            },
        )
    }

    /**
     * One look, taken apart and rebuilt from the wardrobe; see LookViewModel.
     * A missing piece opens the add form the way a gap does, and a saved
     * outfit opens in place of this screen, which has done its job. With
     * [wornPhoto], the photo of what somebody is wearing instead of a look.
     */
    @Composable
    private fun Look(container: AppContainer, lookId: String, navigator: NavHostController, wornPhoto: String? = null) {
        val model: LookViewModel = viewModel(
            factory = viewModelFactory { initializer { LookViewModel(container, lookId, wornPhoto) } }
        )
        val state by model.state.collectAsStateWithLifecycle()

        LaunchedEffect(state.savedOutfitId) {
            val outfitId = state.savedOutfitId ?: return@LaunchedEffect
            model.onSavedOutfitOpened()
            navigator.navigate("$OUTFIT/${Uri.encode(outfitId)}") {
                popUpTo(if (wornPhoto != null) "$WORN/{$WORN_PHOTO}" else "$LOOK/{$LOOK_ID}") { inclusive = true }
            }
        }

        LookScreen(
            state = state,
            onBack = { navigator.popBackStack() },
            onReadAgain = model::onRetry,
            onAddMissing = { wanted -> navigator.openAddFor(wanted) },
            onGarmentOpened = { navigator.openGarment(it) },
            onSave = model::onSaveRequested,
            onDownloadReader = model::onDownloadReader,
            wearing = wornPhoto != null,
        )
    }

    /**
     * The add form, filled in as [wanted] describes: a gap's garment, or a
     * look's missing piece. Encoded because a colour is a hex and `#` ends a
     * URL otherwise -- the form would open on the right type in the wrong
     * colour, which is the kind of wrong that looks like a bad recommendation.
     */
    private fun NavHostController.openAddFor(wanted: PhantomGarment) {
        navigate(
            "$GARMENT_ADD?$WANTED_CATEGORY=${Uri.encode(wanted.category)}" +
                "&$WANTED_TYPE=${Uri.encode(wanted.subcategory.orEmpty())}" +
                "&$WANTED_COLOUR=${Uri.encode(wanted.colorPrimary)}"
        )
    }

    /**
     * The style model as its card shows it: where the download is, its size,
     * whether Home Assistant does the work already, and whether this network
     * may cost money -- read when the card is drawn, which is when it is
     * about to be needed.
     */
    @Composable
    private fun rememberStyleModelState(container: AppContainer): StyleModelState {
        val status by container.styleModel.status.collectAsStateWithLifecycle()
        val syncStatus by container.sync.status.collectAsStateWithLifecycle()
        val metered = remember(status) {
            getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true
        }
        return StyleModelState(
            status = status,
            bytes = container.styleModel.bytes,
            paired = syncStatus.paired,
            metered = metered,
        )
    }

    @Composable
    private fun Wardrobe(
        container: AppContainer,
        /** What another screen asked this one to show, if anything. */
        arrival: WardrobeQuery?,
        onArrivalApplied: () -> Unit,
        onGarmentOpened: (String) -> Unit,
        onAddRequested: () -> Unit,
        onBulkAddRequested: () -> Unit,
    ) {
        val model: WardrobeViewModel = viewModel(
            factory = viewModelFactory { initializer { WardrobeViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()

        RefreshOnReturn(model::refresh)

        // Applied once and then forgotten, so returning to this tab later shows the
        // wardrobe as it was left rather than re-applying a filter from a tap that
        // happened three screens ago. The model is reused across visits -- that is
        // what `restoreState` buys -- so nothing else clears it.
        LaunchedEffect(arrival) {
            if (arrival != null) {
                model.onQueryRequested(arrival)
                onArrivalApplied()
            }
        }

        WardrobeScreen(
            state = state,
            onSearchChanged = model::onSearchChanged,
            onSortToggled = model::onSortToggled,
            onRetry = model::refresh,
            onGarmentOpened = onGarmentOpened,
            onAddRequested = onAddRequested,
            onBulkAddRequested = onBulkAddRequested,
            onFiltersToggled = model::onFiltersToggled,
            onFiltersCleared = model::onFiltersCleared,
            onBrandTapped = model::onBrandTapped,
            onSizeTapped = model::onSizeTapped,
            onCategoryTapped = model::onCategoryTapped,
            onSubcategoryTapped = model::onSubcategoryTapped,
            onSeasonTapped = model::onSeasonTapped,
            onOccasionTapped = model::onOccasionTapped,
            onColorTapped = model::onColorTapped,
            onMaterialTapped = model::onMaterialTapped,
            onArchivedTapped = model::onArchivedTapped,
            onUnderstandRequested = model::onUnderstandRequested,
            onViewSelected = model::onViewSelected,
            onCaptionSelected = model::onCaptionSelected,
        )
    }

    @Composable
    private fun Settings(
        container: AppContainer,
        navigator: NavHostController,
        theme: ThemeChoice,
        onThemeSelected: (ThemeChoice) -> Unit,
    ) {
        val model: SettingsViewModel = viewModel(
            factory = viewModelFactory { initializer { SettingsViewModel(container) } }
        )
        // Whether a restore here replaces the wardrobe in Home Assistant too,
        // which the restore dialog says before a file is picked.
        val syncStatus by container.sync.status.collectAsStateWithLifecycle()
        val state by model.state.collectAsStateWithLifecycle()

        // The system document picker, so a backup can come from anywhere the
        // user can reach -- Downloads, a cloud provider, a file a friend sent --
        // without the app holding storage permissions. Nothing is granted or
        // asked for: the picker hands back a URI for the one document chosen.
        val opener = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri == null) {
                // Dismissed. Not a failure, and not worth a dialog.
                model.onRestoreDismissed()
            } else {
                model.onArchivePicked {
                    contentResolver.openInputStream(uri)
                        ?: throw FileNotFoundException(
                            getString(R.string.error_file_unreadable)
                        )
                }
            }
        }

        // The other direction: the picker creates the file and hands back a URI
        // to write into, so the app never needs to know or name a directory --
        // and the user's own choice of folder is the one it lands in.
        val creator = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip")
        ) { uri ->
            if (uri == null) {
                model.onBackupDismissed()
            } else {
                model.onBackupDestinationPicked {
                    contentResolver.openOutputStream(uri)
                        ?: throw FileNotFoundException(
                            getString(R.string.error_file_unwritable)
                        )
                }
            }
        }

        SettingsScreen(
            state = state,
            // Read from AppCompat rather than held in this app's own state, so
            // the picker cannot disagree with Android's per-app language screen
            // when the choice is changed there instead of here.
            language = languageChoiceFor(
                AppCompatDelegate.getApplicationLocales().toLanguageTags()
            ),
            theme = theme,
            onThemeSelected = onThemeSelected,
            onLanguageSelected = { choice ->
                // AppCompat persists this itself -- that is what the manifest's
                // locales service with autoStoreLocales is for -- and on Android
                // 12 and lower it recreates the activity, which is what makes the
                // screen come back in the new language. Nothing is written to
                // user_preferences: two records of one setting is how they end up
                // disagreeing.
                AppCompatDelegate.setApplicationLocales(
                    choice.languageTag
                        ?.let { LocaleListCompat.forLanguageTags(it) }
                        ?: LocaleListCompat.getEmptyLocaleList()
                )
            },
            // Remembered: it is a PackageManager query, and asking again on every
            // recomposition is an IPC round trip for a string that cannot change
            // while the app is running.
            version = remember { appVersion() },
            // Named the way the app this replaced names its own backups: its
            // Settings screen lists them by that prefix, so one written here
            // into the same folder shows up there.
            onBackupRequested = { creator.launch(backupFilename(System.currentTimeMillis())) },
            onBackupDismissed = model::onBackupDismissed,
            onRestoreRequested = model::onRestoreRequested,
            // Providers disagree about what a .zip is: some report
            // application/zip, some application/octet-stream, and some nothing
            // at all. Filtering on the type would hide the user's own backup
            // from them, so every type is offered and the archive decides.
            onRestoreConfirmed = { opener.launch(arrayOf("*/*")) },
            onArchiveConfirmed = { withSettings -> model.onRestoreConfirmed(withSettings) },
            onRestoreDismissed = model::onRestoreDismissed,
            onTidyRequested = model::onTidyRequested,
            onTidyDismissed = model::onTidyDismissed,
            onRetry = model::refresh,
            cloudSection = { CloudBackup(container) },
            syncSection = { HomeAssistantSync(container) },
            styleModelSection = {
                StyleModelSection(
                    state = rememberStyleModelState(container),
                    onDownload = container.styleModel::start,
                    onCancel = container.styleModel::cancel,
                    onRemove = container.styleModel::remove,
                )
            },
            restoreReplacesSynced = syncStatus.paired,
        )
    }

    /**
     * The Home Assistant section of Settings, with its own model, for the
     * reason the cloud section has one: syncing has its own state, and this
     * screen does not need to know what it is.
     */
    @Composable
    private fun HomeAssistantSync(container: AppContainer) {
        val sync: PhoneSyncViewModel = viewModel(
            factory = viewModelFactory { initializer { PhoneSyncViewModel(container) } }
        )
        val state by sync.state.collectAsStateWithLifecycle()

        // A link the app was opened with, handed over once and forgotten.
        LaunchedEffect(pendingPairing.value) {
            val link = pendingPairing.value ?: return@LaunchedEffect
            pendingPairing.value = null
            sync.onPairingLinkReceived(link)
        }

        // And a scan the welcome screen could not start, said here.
        LaunchedEffect(pendingScanFailure.value) {
            if (!pendingScanFailure.value) return@LaunchedEffect
            pendingScanFailure.value = false
            sync.onScannerUnavailable()
        }

        PhoneSyncSection(
            state = state,
            onConnect = sync::onConnect,
            onFormEdited = sync::onFormEdited,
            onSyncNow = sync::onSyncNow,
            onDisconnect = sync::onDisconnect,
            onBackgroundChanged = sync::onBackgroundChanged,
            onWifiOnlyChanged = sync::onWifiOnlyChanged,
            onScanRequested = {
                scanPairingCode(
                    onLink = sync::onPairingLinkReceived,
                    onUnavailable = sync::onScannerUnavailable,
                )
            },
            onOfferTaken = sync::onOfferTaken,
        )
    }

    /**
     * Read the QR code Settings in the browser shows, with Google's code
     * scanner.
     *
     * That scanner rather than a camera screen of this app's own: it is Play
     * services' activity, so this app asks for no camera permission and draws
     * no viewfinder, and it is the same component ML Kit's background removal
     * already depends on being there. Where it is not -- a phone without Play
     * services -- the failure says so and points at the camera app, which
     * opens the same link through the manifest's `wardrobapp://` filter, and
     * at typing, which always works.
     *
     * A scan somebody backs out of is cancelled, which is neither listener's:
     * there is nothing to say about it.
     *
     * Two callers: the Home Assistant section in Settings, which hands what
     * was read to its own model, and the welcome screen, which has no model
     * and hands it to Settings instead; hence callbacks rather than a model.
     */
    private fun scanPairingCode(onLink: (String?) -> Unit, onUnavailable: () -> Unit) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        try {
            GmsBarcodeScanning.getClient(this, options).startScan()
                .addOnSuccessListener { barcode -> onLink(barcode.rawValue) }
                .addOnFailureListener { onUnavailable() }
        } catch (_: RuntimeException) {
            onUnavailable()
        }
    }

    /**
     * The Google Drive section of Settings.
     *
     * Its own model and its own launcher, kept here rather than in
     * [SettingsScreen] so that screen stays a screen: the sign-in is an activity
     * result, which needs somewhere with a launcher to live.
     */
    @Composable
    private fun CloudBackup(container: AppContainer) {
        val cloud: CloudBackupViewModel = viewModel()
        val state by cloud.state.collectAsStateWithLifecycle()
        val syncStatus by container.sync.status.collectAsStateWithLifecycle()

        // A cancelled sign-in comes back with no data, which the model reads as
        // "nothing happened" -- there is no failure to report when somebody
        // closed the tab themselves.
        val signIn = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result -> cloud.onAuthorizationResult(result.data) }

        CloudBackupSection(
            state = state,
            // Nothing launched when there is nothing to launch: the model has put
            // the reason on screen already.
            onConnect = { cloud.authorizationIntent()?.let(signIn::launch) },
            onDisconnect = cloud::onSignOutRequested,
            onBackUp = cloud::onBackUpRequested,
            onRefresh = cloud::refresh,
            onRestore = { backup, withSettings -> cloud.onRestoreRequested(backup, withSettings) },
            onFailureDismissed = cloud::onFailureDismissed,
            onRestoredDismissed = cloud::onRestoredDismissed,
            onScheduleChanged = cloud::onScheduleChanged,
            onFrequencyChanged = cloud::onFrequencyChanged,
            onRetentionChanged = cloud::onRetentionChanged,
            onWifiOnlyChanged = cloud::onWifiOnlyChanged,
            onBatteryChanged = cloud::onBatteryChanged,
            syncsWithHomeAssistant = syncStatus.paired,
        )
    }

    @Composable
    private fun Outfits(
        container: AppContainer,
        /** A garment another screen asked this one to build around, if any. */
        seedGarmentId: String?,
        onSeedApplied: () -> Unit,
        onGarmentOpened: (String) -> Unit,
        onOutfitOpened: (String) -> Unit,
        onBuildRequested: () -> Unit,
        onTrainRequested: () -> Unit,
        onInspirationRequested: () -> Unit,
        /** A photo of what somebody is wearing has been stored, as this reference; see Look. */
        onWornPhotoStored: (String) -> Unit,
    ) {
        val model: OutfitsViewModel = viewModel(
            factory = viewModelFactory { initializer { OutfitsViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()

        // A photo of what is being worn, from either place, stored before it
        // is read: storing is what turns it upright (a camera's photo is often
        // sideways with a tag saying so, which Gemini Nano would not read) and
        // gives it a reference that outlives the picker's permission. Not
        // cropped: the whole of somebody is the point.
        val scope = rememberCoroutineScope()
        val work = remember(container) { PhonePhotoWork(container) }
        val storeWorn: (Uri) -> Unit = { uri ->
            scope.launch {
                runCatching { work.store(uri) }
                    .onSuccess(onWornPhotoStored)
                    .onFailure { Log.w("WornPhoto", "The photo of what is worn could not be stored: $it") }
            }
        }
        val wornPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri -> uri?.let(storeWorn) }
        val wornDestination = remember { cameraDestination() }
        val wornCamera = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { taken -> if (taken) storeWorn(wornDestination) }

        RefreshOnReturn(model::refresh)

        // Applied once and then forgotten, so coming back to this tab later shows
        // the batch as it was left rather than re-running a request from a garment
        // screen three visits ago. Asking for it also generates, since arriving on
        // a screen that shows nothing until you tap a button would answer "what
        // goes with this?" with a blank page.
        LaunchedEffect(seedGarmentId) {
            if (seedGarmentId != null) {
                model.onSeedRequested(seedGarmentId)
                onSeedApplied()
            }
        }

        OutfitsScreen(
            state = state,
            onSeasonTapped = model::onSeasonTapped,
            onOccasionTapped = model::onOccasionTapped,
            onGenerate = model::generate,
            onSeedCleared = model::onSeedCleared,
            onKeep = model::onKeepRequested,
            onKeepDismissed = model::onKeepDismissed,
            onArchivedToggled = model::onArchivedToggled,
            onSave = model::onSaveRequested,
            onRate = model::onRated,
            onSwap = model::onSwapRequested,
            onPinToggled = model::onPinToggled,
            onDeleteRequested = model::onDeleteRequested,
            onDeleteConfirmed = model::onDeleteConfirmed,
            onDeleteDismissed = model::onDeleteDismissed,
            onGarmentOpened = onGarmentOpened,
            onOutfitOpened = onOutfitOpened,
            onBuildRequested = onBuildRequested,
            onTrainRequested = onTrainRequested,
            // Always: the phone embeds a look itself now, with the model the
            // app carries, so a look moves the suggestions with or without
            // Home Assistant.
            onInspirationRequested = onInspirationRequested,
            // Always, as a look's screen is: the screen it opens says whether
            // Gemini Nano can read the photo, and offers the download if not.
            onWornPhotoRequested = { fromCamera ->
                if (fromCamera) {
                    // A phone with no camera app has the gallery still.
                    try {
                        wornCamera.launch(wornDestination)
                    } catch (_: ActivityNotFoundException) {
                        wornPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                } else {
                    wornPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            },
        )
    }

    @Composable
    private fun GarmentForm(
        container: AppContainer,
        garmentId: String?,
        navigator: NavHostController,
        /** What a gap suggested, when the form was opened from one. */
        wanted: PhantomGarment? = null,
        /** An address from outside, waiting to be offered. Null when adding normally. */
        sharedLink: MutableState<String?>? = null,
    ) {
        val model = viewModel<GarmentFormViewModel>(
            factory = viewModelFactory {
                initializer { GarmentFormViewModel(container, garmentId, wanted) }
            }
        ).model
        val state by model.state.collectAsStateWithLifecycle()

        // Leaving is the activity's business, not the model's: the model reports
        // that it saved, and this is what that means for the back stack.
        LaunchedEffect(state.saved) {
            if (state.saved) navigator.popBackStack()
        }

        // Handed to the model once and then cleared, so rotating the phone or
        // coming back to this screen does not ask about the same link again.
        val pending = sharedLink?.value
        LaunchedEffect(pending) {
            if (pending != null) {
                model.onSharedLinkReceived(pending)
                // Safe-call assignment: `pending` being non-null implies the
                // state is there, but only to a reader.
                sharedLink?.value = null
            }
        }

        GarmentFormFor(model = model, onBack = { navigator.popBackStack() })
    }

    /**
     * The garment form, wired to a model: its photo launchers, and every field.
     *
     * One composable for the two places the form is drawn -- on its own, and as
     * each garment of bulk add's queue -- so that a field added to the form is
     * wired once and shows up in both. Bulk add had a form of its own before, and
     * every field added here since was one it did not have.
     *
     * What differs between the two is decided by the caller and passed in: where
     * back goes, and [batch], the queue around the garment when it is one of
     * several.
     */
    @Composable
    private fun GarmentFormFor(
        model: GarmentFormScreenModel<Uri>,
        onBack: () -> Unit,
        batch: GarmentBatch? = null,
    ) {
        val state by model.state.collectAsStateWithLifecycle()

        // Every photo comes in through here, from the gallery or from the camera:
        // both launchers below hand their result to the crop screen, and only what
        // comes back from it is stored. The ratio is fixed at 3:4, which is the
        // shape every screen shows a garment photo in -- see cropTo3by4.
        val cropOutput = remember { cropDestination() }
        val colors = MaterialTheme.colorScheme
        val cropper = rememberLauncherForActivityResult(CropImageContract()) { result ->
            when {
                result.isSuccessful -> result.uriContent?.let(model::onPhotoPicked)
                // Cancelling is not a failure: it means no photo, the same as
                // backing out of the picker, and it says so by having no error.
                result.error != null -> model.onCropFailed()
                else -> Unit
            }
        }

        // The same crop screen again, for a photo already in the form: bulk add's
        // queue brings photos that skipped it on the way in -- thirty crop screens
        // in a row is the tedium bulk add exists to remove -- so a crop is offered
        // per garment instead. Its own launcher because its answer replaces a
        // photo rather than adding one; the scratch file is shared, since only one
        // crop is ever open and its result is stored before the next can begin.
        val recropper = rememberLauncherForActivityResult(CropImageContract()) { result ->
            when {
                result.isSuccessful -> result.uriContent?.let(model::onPhotoCropped)
                // Backing out of a re-crop means the photo is fine as it is.
                result.error != null -> model.onCropFailed()
                else -> Unit
            }
        }

        // Always the photo rather than the cut-out on top of it: a crop of a
        // cut-out is a crop of a smaller photo, and the framing being chosen is
        // the garment's own.
        val recrop: () -> Unit = {
            state.form.imageUris.getOrNull(state.form.selectedImageIndex)?.let { photo ->
                recropper.launch(cropTo3by4(photo.toUri(), cropOutput, colors))
            }
        }

        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri -> uri?.let { cropper.launch(cropTo3by4(it, cropOutput, colors)) } }

        // Where the camera will write, minted per composition rather than per tap:
        // the contract needs the destination before it launches, and a file that
        // changed between launching and answering would leave the photo unread.
        val destination = remember { cameraDestination() }
        val camera = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { taken ->
            // False means dismissed, or a camera app that wrote nothing. Neither is
            // a failure worth a dialog; the file is cleaned up either way once the
            // photo has been stored.
            if (taken) cropper.launch(cropTo3by4(destination, cropOutput, colors))
        }

        GarmentFormScreen(
            state = state,
            isEditing = model.isEditing,
            brandSuggestions = model::suggestionsFor,
            onBack = onBack,
            onAddPhoto = {
                picker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onTakePhoto = {
                try {
                    camera.launch(destination)
                } catch (_: ActivityNotFoundException) {
                    // A device with no camera app at all. Rare, and better said
                    // than crashed on -- which is what launching an unhandled
                    // intent does.
                    model.onCameraUnavailable()
                }
            },
            onPhotoSelected = model::onPhotoSelected,
            onPhotoRemoved = model::onPhotoRemoved,
            onRemoveBackground = model::onRemoveBackground,
            onUndoBackground = model::onUndoBackground,
            onCategorySelected = model::onCategorySelected,
            onSubcategoryToggled = model::onSubcategoryToggled,
            onSeasonToggled = model::onSeasonToggled,
            onColorToggled = model::onColorToggled,
            onBrandChanged = model::onBrandChanged,
            onSizeChanged = model::onSizeChanged,
            onTagsChanged = model::onTagsChanged,
            onMaterialToggled = model::onMaterialToggled,
            onAttributesChanged = model::onAttributesChanged,
            onSave = { model.onSaveRequested() },
            onSaveAnyway = { model.onSaveRequested(force = true) },
            onDuplicatesDismissed = model::onDuplicateWarningDismissed,
            onErrorDismissed = model::onErrorDismissed,
            onImportUrlChanged = model::onImportUrlChanged,
            onImportRequested = model::onImportRequested,
            onSharedLinkConfirmed = model::onSharedLinkConfirmed,
            onSharedLinkDismissed = model::onSharedLinkDismissed,
            onImportProblemDismissed = model::onImportProblemDismissed,
            batch = batch,
            // Only in a queue; see recropper.
            onCrop = recrop.takeIf { batch != null },
        )
    }

    /**
     * Cataloguing several garments at once: a queue of photos, and the garment
     * form opened on each in turn.
     *
     * The picker takes many photos and none of them goes through the crop screen on
     * the way in: thirty crop screens in a row is the tedium this exists to remove.
     * Cropping is offered per garment in its form instead, beside background
     * removal, so it is a tap where it is wanted rather than a gate on every photo.
     */
    @Composable
    private fun BulkAdd(
        container: AppContainer,
        onboarding: OnboardingPreference,
        navigator: NavHostController,
    ) {
        val model: BulkAddViewModel = viewModel(
            factory = viewModelFactory { initializer { BulkAddViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()
        val form by model.form.collectAsStateWithLifecycle()

        // The one first-step the wardrobe cannot be asked about afterwards: a
        // garment added in bulk is an ordinary garment row, and nothing on it says
        // how it arrived. So it is recorded as it happens.
        //
        // Two rather than one, and this session's own count rather than a total:
        // one photo through this screen is the job the first row already covers,
        // and the row is about the drawerful. Written on the way past rather than
        // on the way out, because leaving is a back gesture that owes nobody an
        // announcement.
        val drawerful = state.queue.added >= BULK_ADD_MINIMUM
        LaunchedEffect(drawerful) {
            if (drawerful) onboarding.bulkAddUsed = true
        }

        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(BulkAddState.MAX_PHOTOS)
        ) { uris -> model.onPhotosPicked(uris) }

        BulkAddScreen(
            state = state,
            garment = form,
            onBack = { navigator.popBackStack() },
            onChoosePhotos = {
                picker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onErrorDismissed = model::onErrorDismissed,
        ) { garment ->
            GarmentFormFor(
                model = garment,
                onBack = { navigator.popBackStack() },
                batch = GarmentBatch(queue = state.queue, onSkip = model::onSkipRequested),
            )
        }
    }

    /**
     * Building an outfit by hand, or changing one already saved.
     *
     * One screen and one model for both, told apart by whether there is an id --
     * the same shape as the garment form, and for the same reason: two of them
     * would be two that drift.
     */
    @Composable
    private fun OutfitEdit(
        container: AppContainer,
        outfitId: String?,
        navigator: NavHostController,
    ) {
        val model: OutfitEditViewModel = viewModel(
            factory = viewModelFactory {
                initializer { OutfitEditViewModel(container, outfitId) }
            }
        )
        val state by model.state.collectAsStateWithLifecycle()

        // Leaving is the activity's business: the model reports that it wrote the
        // row, and this is what that means for the back stack.
        LaunchedEffect(state.saved) {
            if (state.saved) navigator.popBackStack()
        }

        OutfitEditScreen(
            state = state,
            isEditing = model.isEditing,
            onBack = { navigator.popBackStack() },
            onNameChanged = model::onNameChanged,
            onSearchChanged = model::onSearchChanged,
            onGarmentToggled = model::onGarmentToggled,
            onOccasionTapped = model::onOccasionTapped,
            onSeasonTapped = model::onSeasonTapped,
            onSave = model::onSaveRequested,
            onErrorDismissed = model::onErrorDismissed,
        )
    }

    @Composable
    private fun OutfitDetail(
        container: AppContainer,
        outfitId: String,
        navigator: NavHostController,
    ) {
        val model: OutfitDetailViewModel = viewModel(
            factory = viewModelFactory {
                initializer { OutfitDetailViewModel(container, outfitId) }
            }
        )
        val state by model.state.collectAsStateWithLifecycle()

        // Leaving is the activity's business, not the model's, as with the form
        // reporting that it saved and the garment detail reporting a deletion.
        LaunchedEffect(state.deleted) {
            if (state.deleted) navigator.popBackStack()
        }

        OutfitDetailScreen(
            state = state,
            onBack = { navigator.popBackStack() },
            onGarmentOpened = { navigator.openGarment(it) },
            onRate = model::onRated,
            onEdit = { navigator.navigate("$OUTFIT_EDIT/${Uri.encode(outfitId)}") },
            onDelete = model::onDeleteRequested,
            onDeleteConfirmed = model::onDeleteConfirmed,
            onDeleteDismissed = model::onDeleteDismissed,
            onRetry = model::refresh,
        )
    }

    @Composable
    private fun Statistics(
        container: AppContainer,
        onLinkRequested: (WardrobeLink?) -> Unit,
        onGarmentOpened: (String) -> Unit,
        onGapAddRequested: (PhantomGarment) -> Unit,
        onShoppingCheckRequested: () -> Unit,
    ) {
        val model: StatisticsViewModel = viewModel(
            factory = viewModelFactory { initializer { StatisticsViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()

        // Re-read on the way back, as the analytics tab did: retiring a garment
        // from its detail screen moves two of these tiles, and a stale page would
        // disagree with the wardrobe you just came from.
        RefreshOnReturn(model::refresh)

        StatisticsScreen(
            state = state,
            onCategoryTapped = model::onCategoryTapped,
            onLinkRequested = onLinkRequested,
            onGarmentOpened = onGarmentOpened,
            onBrandSortChanged = model::onBrandSortChanged,
            onSectionTapped = model::onSectionTapped,
            onEverySectionShown = model::onEverySectionShown,
            onArchived = model::onArchived,
            onGapAddRequested = onGapAddRequested,
            onRetry = model::refresh,
            // Always, on the phone: with neither Gemini Nano nor the style
            // model a photo is read as nothing, and the screen says so.
            onShoppingCheckRequested = onShoppingCheckRequested,
        )
    }

    /**
     * Before you buy; see ShoppingCheckViewModel. The photo is not cropped --
     * a shop's photo is whatever it is -- and either picker hands it straight
     * to the model, which stores, reads and checks it.
     */
    @Composable
    private fun ShoppingCheck(container: AppContainer, navigator: NavHostController) {
        val model: ShoppingCheckViewModel = viewModel(
            factory = viewModelFactory { initializer { ShoppingCheckViewModel(container) } }
        )
        val state by model.state.collectAsStateWithLifecycle()

        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri -> uri?.let(model::onPhotoPicked) }
        val destination = remember { cameraDestination() }
        val camera = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { taken -> if (taken) model.onPhotoPicked(destination) }
        val choose = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

        ShoppingCheckScreen(
            state = state,
            onBack = { navigator.popBackStack() },
            onTakePhoto = {
                // A phone with no camera app has the gallery still.
                try {
                    camera.launch(destination)
                } catch (_: ActivityNotFoundException) {
                    choose()
                }
            },
            onChoosePhoto = choose,
            onBought = { wanted -> navigator.openAddFor(wanted) },
            onGarmentOpened = { navigator.openGarment(it) },
        )
    }

    @Composable
    private fun GarmentDetail(
        container: AppContainer,
        garmentId: String,
        navigator: NavHostController,
        onBuildOutfit: (String) -> Unit,
    ) {
        val model: GarmentDetailViewModel = viewModel(
            factory = viewModelFactory {
                initializer { GarmentDetailViewModel(container, garmentId) }
            }
        )
        val state by model.state.collectAsStateWithLifecycle()

        // Leaving is the activity's business, not the model's: the model reports
        // that the garment is gone, and this is what that means for the back
        // stack. Same shape as the form reporting that it saved.
        LaunchedEffect(state.deleted) {
            if (state.deleted) navigator.popBackStack()
        }

        GarmentDetailScreen(
            state = state,
            onBack = { navigator.popBackStack() },
            onPhotoSelected = model::onPhotoSelected,
            onEdit = { navigator.navigate("$GARMENT_EDIT/${Uri.encode(garmentId)}") },
            onRetry = model::refresh,
            onRemoveBackground = model::onRemoveBackground,
            onUndoBackground = model::onUndoBackground,
            onBuildOutfit = { onBuildOutfit(garmentId) },
            onRetire = model::onRetireRequested,
            onReturnToWardrobe = model::onReturnedToWardrobe,
            onDelete = model::onDeleteRequested,
            onConfirmed = model::onConfirmed,
            onConfirmationDismissed = model::onConfirmationDismissed,
            onActionErrorDismissed = model::onActionErrorDismissed,
        )
    }

    /**
     * Re-read the database whenever a screen comes back to the front.
     *
     * The tab screens' models outlive a trip away from them -- that is what
     * `saveState` is for -- so without this, a garment added, edited or restored
     * elsewhere would not appear until the app was restarted. It showed up first
     * as a garment saved from the form and still missing from the list behind it.
     *
     * The first resume reloads what the model's own construction already loaded.
     * That is a wasted query against a local database, taken deliberately: the
     * alternative is for a screen to depend on the effect firing to show
     * anything at all.
     */
    @Composable
    private fun RefreshOnReturn(refresh: () -> Unit) {
        // And whenever a sync changes the wardrobe while the screen is showing
        // it, or an undo puts a deleted garment back -- the two changes that
        // arrive without anybody leaving the screen.
        val container = AppContainer.get(applicationContext)
        val synced by container.sync.changes.collectAsStateWithLifecycle()
        val restored by container.undo.restored.collectAsStateWithLifecycle()
        LifecycleResumeEffect(synced, restored) {
            refresh()
            onPauseOrDispose { }
        }
    }

    /**
     * Light or dark icons in the system bars.
     *
     * The bars themselves are transparent -- that is what `enableEdgeToEdge` did --
     * so what is left to decide is whether the clock and the back gesture hint are
     * drawn dark (for a light app) or light (for a dark one). That call is made
     * from the app's own resolved theme rather than the device's, which is the
     * whole point: a phone in light mode showing this app in dark would otherwise
     * put dark icons on a dark background.
     *
     * A SideEffect because it mutates the window, which is not Compose state: it
     * has to run after a successful composition and re-run whenever the answer
     * changes.
     */
    @Composable
    private fun SystemBarIcons(dark: Boolean) {
        SideEffect {
            WindowInsetsControllerCompat(window, window.decorView).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    /**
     * A file for the camera to write into, as a URI it is allowed to use.
     *
     * In the cache, because this is the full-resolution original and the wardrobe
     * keeps its own scaled copy: once the photo is stored this file is spent. One
     * fixed name rather than one per capture, so the next photo overwrites it and
     * at most one is ever lying around for the system to reclaim.
     *
     * Through FileProvider because handing a camera app a `file://` path has thrown
     * FileUriExposedException since Android 7.
     */
    private fun cameraDestination(): Uri {
        val directory = File(cacheDir, "camera").also { it.mkdirs() }
        val file = File(directory, "capture.jpg")
        return FileProvider.getUriForFile(this, "$packageName.camera", file)
    }

    /**
     * A file for the crop screen to write into, on the same terms.
     *
     * Its own directory rather than the camera's, so a capture and the cropped copy
     * of it are never the same file being read and written at once. Otherwise the
     * reasoning above applies unchanged: spent once stored, one fixed name, and a
     * provider URI because a `file://` one handed to an activity is a
     * FileUriExposedException waiting to happen.
     */
    private fun cropDestination(): Uri {
        val directory = File(cacheDir, "crop").also { it.mkdirs() }
        val file = File(directory, "cropped.jpg")
        return FileProvider.getUriForFile(this, "$packageName.camera", file)
    }

    /**
     * A second link, while the app is already open.
     *
     * Without this the activity keeps the intent it was created with and a link
     * tapped now does nothing -- the launcher brings the existing task forward
     * rather than starting a new activity. Setting the intent is what makes the
     * value read in `onCreate` see it, since that read happens again on
     * recreation.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        importUrlFrom(intent)?.let { pendingLink.value = it }
        pairingLinkFrom(intent)?.let { pendingPairing.value = it }
    }

    /**
     * The pairing link an intent carries, if it is one: `wardrobapp://pair?...`,
     * as the browser's QR code holds it. Read whole and handed on as text, for
     * pairingOfferOf to decide what it says; that is common code, and tested
     * there.
     */
    private fun pairingLinkFrom(intent: Intent?): String? =
        intent?.data?.takeIf { it.scheme == APP_SCHEME && it.host == PAIR_HOST }?.toString()

    /**
     * The address an intent is asking to import, if any.
     *
     * Two shapes, because there are two ways in. A `wardrobapp://...?importUrl=`
     * link is what the app this replaced handles, and keeping it means a QR code or a
     * link that works there works here. A plain `ACTION_SEND` of text is the one
     * people actually use: the share sheet from a browser, which the manifest also
     * declares.
     *
     * Nothing is validated here -- that is the form's job, and it has to be, since
     * a refusal is something to show a person rather than to swallow at the door.
     */
    private fun importUrlFrom(intent: Intent?): String? {
        if (intent == null) return null

        val fromDeepLink = intent.data
            ?.takeIf { it.scheme == APP_SCHEME }
            ?.getQueryParameter(IMPORT_URL)
        if (!fromDeepLink.isNullOrBlank()) return fromDeepLink

        if (intent.action == Intent.ACTION_SEND) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) return shared
        }

        return null
    }

    /** What the installed package says this build is. */
    private fun appVersion(): AppVersion {
        val info = packageManager.getPackageInfo(packageName, 0)
        return AppVersion(
            name = info.versionName ?: "unknown",
            // Through the compat helper because the long form arrived in API 28
            // and this app supports 24.
            code = PackageInfoCompat.getLongVersionCode(info),
        )
    }

    /**
     * Whether this installation has never been updated, which is what a fresh
     * install is: Android records when the app was first installed and when it
     * was last replaced, and they are the same moment until the first update.
     */
    private fun neverUpdated(): Boolean {
        val info = packageManager.getPackageInfo(packageName, 0)
        return info.firstInstallTime == info.lastUpdateTime
    }

    /**
     * Go where a release note says its change can be seen.
     *
     * The tabs as the bottom bar switches to them, so following a note leaves
     * the back stack as tapping the tab would; the rest pushed, as the buttons
     * that open them do.
     */
    private fun NavHostController.open(destination: AppDestination) {
        when (destination) {
            AppDestination.HOME -> switchTo(HOME)
            AppDestination.WARDROBE -> switchTo(WARDROBE)
            AppDestination.OUTFITS -> switchTo(OUTFITS)
            AppDestination.STATISTICS -> switchTo(STATISTICS)
            AppDestination.SETTINGS -> switchTo(SETTINGS)
            AppDestination.NEW_GARMENT -> navigate(GARMENT_ADD)
            AppDestination.BULK_ADD -> navigate(GARMENT_BULK_ADD)
            AppDestination.NEW_OUTFIT -> navigate(OUTFIT_BUILD)
        }
    }

    /**
     * Open a garment.
     *
     * The id is encoded rather than concatenated: it is opaque, and one
     * containing a separator would otherwise navigate somewhere else entirely.
     */
    private fun NavHostController.openGarment(id: String) {
        navigate("$GARMENT/${Uri.encode(id)}")
    }

    /**
     * Move between tabs without stacking them.
     *
     * Without this, switching tabs four times leaves four entries on the stack
     * and back walks through the history instead of leaving -- and each visit
     * builds a second copy of the screen's state.
     *
     * [HOME] by name rather than `graph.startDestinationId`, which is what this
     * said until the onboarding flow arrived. On a first launch the graph starts
     * on the flow, which is popped off the moment the flow ends -- and a
     * `popUpTo` naming a destination that is no longer on the stack does nothing
     * at all, which is precisely the stacking this exists to prevent. Home is the
     * app's root either way, so on every other launch this is the same
     * destination under a name that cannot move.
     */
    private fun NavHostController.switchTo(route: String) {
        navigate(route) {
            popUpTo(HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    private companion object {
        const val GARMENT = "garment"
        const val OUTFIT = "outfit"
        const val OUTFIT_ID = "outfitId"
        // Deliberately not "garment/add" and "garment/edit": the detail route is
        // "garment/{garmentId}", which would match both of them as an id, and
        // whether it wins is down to how the matcher ranks a literal segment
        // against an argument. Distinct prefixes leave nothing to rank.
        // Built by hand rather than suggested, and changing one already saved.
        // Distinct prefixes for the same reason the garment routes have them: the
        // outfit detail route is "outfit/{outfitId}", which would match a literal
        // segment as an id.
        const val OUTFIT_BUILD = "build-outfit"
        const val OUTFIT_EDIT = "edit-outfit"

        /** A training session: ten outfit ideas rated in a row. Not a tab, so no bar. */
        const val TASTE_TRAINING = "train-taste"

        /** The looks a reader likes, reached from the outfits tab; likewise not a tab. */
        const val INSPIRATION = "inspiration"

        /** One look, taken apart: "look/{lookId}". */
        const val LOOK = "look"
        const val LOOK_ID = "lookId"

        /** Before you buy: a photo from a shop, checked against the wardrobe. Reached from statistics. */
        const val SHOPPING_CHECK = "shopping-check"

        /** A photo of what somebody is wearing, taken apart the same way: "worn/{wornPhoto}". */
        const val WORN = "worn"
        const val WORN_PHOTO = "wornPhoto"

        /**
         * The first-launch flow.
         *
         * One destination rather than three, with the step held in
         * `rememberSaveable`. Three routes would work too -- the design allows
         * either -- but the step has to survive the activity being recreated,
         * which is what a language tap does on Android 12 and lower, and saved
         * state is the shortest way to say that.
         */
        const val ONBOARDING = "onboarding"

        const val GARMENT_ADD = "add-garment"
        const val GARMENT_BULK_ADD = "add-garments"
        const val GARMENT_EDIT = "edit-garment"
        const val GARMENT_ID = "garmentId"

        /**
         * What a gap suggested, carried to the add form.
         *
         * Query parameters rather than path segments, so plain `add-garment` still
         * matches the same destination: every existing way into this screen -- the
         * home button, the wardrobe's plus, a shared link -- navigates without
         * them and gets an empty form, which is what it always got.
         */
        const val WANTED_CATEGORY = "wantedCategory"
        const val WANTED_TYPE = "wantedType"
        const val WANTED_COLOUR = "wantedColour"

        /**
         * The scheme and parameter the app this replaced already answers to.
         *
         * Kept identical on purpose: a QR code or a saved link made for the app
         * this replaced opens this one the same way, so nothing anyone has lying
         * around stopped working when the app changed underneath it.
         */
        const val APP_SCHEME = "wardrobapp"
        const val IMPORT_URL = "importUrl"
        // The host of a pairing link; PairingLink.kt writes it.
        const val PAIR_HOST = "pair"
    }
}
