package com.qingyu.app.ui

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.qingyu.app.data.repo.QingyuRepository
import com.qingyu.app.ui.chat.ChatScreen
import com.qingyu.app.ui.chat.MessagesScreen
import com.qingyu.app.ui.home.HomeScreen
import com.qingyu.app.ui.legal.ConsentDialog
import com.qingyu.app.ui.legal.LegalContent
import com.qingyu.app.ui.legal.LegalScreen
import com.qingyu.app.ui.navigation.Routes
import com.qingyu.app.ui.onboarding.OnboardingScreen
import com.qingyu.app.ui.onboarding.PersonaReviewScreen
import com.qingyu.app.ui.onboarding.WelcomeScreen
import com.qingyu.app.ui.profile.AccountSecurityScreen
import com.qingyu.app.ui.profile.EditPersonaScreen
import com.qingyu.app.ui.profile.FiltersScreen
import com.qingyu.app.ui.profile.OnlineModeScreen
import com.qingyu.app.ui.profile.ProfileScreen
import com.qingyu.app.ui.profile.SettingsAiScreen
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.InkBrown
import com.qingyu.app.ui.theme.MutedBrown
import com.qingyu.app.ui.theme.WarmCream
import com.qingyu.app.ui.vm.AppViewModel
import com.qingyu.app.ui.vm.AppViewModelFactory
import kotlinx.coroutines.launch

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun QingyuRoot(repository: QingyuRepository) {
    val factory = remember(repository) { AppViewModelFactory(repository) }
    val vm: AppViewModel = viewModel(factory = factory)
    val persona by vm.persona.collectAsState()
    val bootstrapped by vm.bootstrapped.collectAsState()
    val consentAccepted by vm.consentAccepted.collectAsState()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val status by vm.statusMessage.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val viewingLegal = currentRoute == Routes.TERMS || currentRoute == Routes.PRIVACY

    LaunchedEffect(status) {
        val msg = status ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearStatusMessage()
    }

    if (!bootstrapped) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = CoralPeach)
        }
        return
    }

    // Lock start destination once after bootstrap so persona updates
    // (onboarding complete / redo AI chat) do not recreate NavHost and skip pages.
    val startDestination = remember {
        if (persona.onboardingCompleted) Routes.MAIN else Routes.WELCOME
    }

    // Root Scaffold must not consume system bar insets — child screens / nested
    // Scaffolds each apply statusBarsPadding / TopAppBar insets exactly once.
    Scaffold(
        containerColor = WarmCream,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { scaffoldPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(scaffoldPadding)
        ) {
            composable(Routes.WELCOME) {
                WelcomeScreen(
                    initialNickname = persona.nickname,
                    onContinue = { nickname ->
                        vm.saveNickname(nickname) {
                            navController.navigate(Routes.ONBOARDING) {
                                popUpTo(Routes.WELCOME) { inclusive = true }
                            }
                        }
                    }
                )
            }
            composable(Routes.ONBOARDING) {
                val canGoBack = navController.previousBackStackEntry != null
                OnboardingScreen(
                    nickname = persona.nickname.ifBlank { "轻遇旅人" },
                    vm = vm,
                    onBack = if (canGoBack) {
                        { navController.popBackStack() }
                    } else {
                        null
                    },
                    onFinished = { turns ->
                        vm.completeOnboarding(persona.nickname.ifBlank { "轻遇旅人" }, turns) {
                            navController.navigate(Routes.PERSONA_REVIEW) {
                                popUpTo(Routes.ONBOARDING) { inclusive = true }
                            }
                        }
                    }
                )
            }
            composable(Routes.PERSONA_REVIEW) {
                val current by vm.persona.collectAsState()
                PersonaReviewScreen(
                    persona = current,
                    onEdit = { navController.navigate(Routes.EDIT_PERSONA) },
                    onConfirm = {
                        navController.navigate(Routes.MAIN) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }
            composable(Routes.MAIN) {
                MainTabs(
                    vm = vm,
                    onOpenChat = { matchId -> navController.navigate(Routes.chat(matchId)) },
                    onEditPersona = { navController.navigate(Routes.EDIT_PERSONA) },
                    onOpenFilters = { navController.navigate(Routes.FILTERS) },
                    onOpenAiSettings = { navController.navigate(Routes.SETTINGS_AI) },
                    onOpenOnline = { navController.navigate(Routes.ONLINE) },
                    onOpenTerms = { navController.navigate(Routes.TERMS) },
                    onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                    onOpenAccountSecurity = { navController.navigate(Routes.ACCOUNT_SECURITY) },
                    onRedoOnboarding = {
                        vm.redoOnboarding {
                            navController.navigate(Routes.ONBOARDING) {
                                popUpTo(Routes.MAIN) { inclusive = false }
                            }
                        }
                    }
                )
            }
            composable(
                route = Routes.CHAT,
                arguments = listOf(navArgument("matchId") { type = NavType.StringType })
            ) { entry ->
                val matchId = entry.arguments?.getString("matchId").orEmpty()
                ChatScreen(
                    matchId = matchId,
                    vm = vm,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.EDIT_PERSONA) {
                val current by vm.persona.collectAsState()
                EditPersonaScreen(
                    persona = current,
                    onSave = { updated ->
                        vm.savePersona(updated) { navController.popBackStack() }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.FILTERS) {
                val filters by vm.filters.collectAsState()
                FiltersScreen(
                    filters = filters,
                    onSave = { f ->
                        vm.saveFilters(f) { navController.popBackStack() }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.SETTINGS_AI) {
                val config by vm.llmConfig.collectAsState()
                SettingsAiScreen(
                    config = config,
                    onSave = { c ->
                        vm.saveLlmConfig(c) { navController.popBackStack() }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.ONLINE) {
                OnlineModeScreen(
                    vm = vm,
                    onBack = { navController.popBackStack() },
                    onOpenTerms = { navController.navigate(Routes.TERMS) },
                    onOpenPrivacy = { navController.navigate(Routes.PRIVACY) }
                )
            }
            composable(Routes.TERMS) {
                LegalScreen(
                    title = LegalContent.TERMS_TITLE,
                    body = LegalContent.termsBody,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.PRIVACY) {
                LegalScreen(
                    title = LegalContent.PRIVACY_TITLE,
                    body = LegalContent.privacyBody,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.ACCOUNT_SECURITY) {
                AccountSecurityScreen(
                    vm = vm,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }

    if (!consentAccepted && !viewingLegal) {
        ConsentDialog(
            onAgree = { vm.setConsentAccepted(true) },
            onOpenTerms = { navController.navigate(Routes.TERMS) },
            onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
            onDecline = {
                scope.launch {
                    snackbarHostState.showSnackbar("需同意用户协议与隐私政策后才能使用轻遇")
                }
                (context as? Activity)?.finishAffinity()
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTabs(
    vm: AppViewModel,
    onOpenChat: (String) -> Unit,
    onEditPersona: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenOnline: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAccountSecurity: () -> Unit,
    onRedoOnboarding: () -> Unit
) {
    val tabs = listOf(
        Tab("home", "今日推荐", Icons.Outlined.Explore),
        Tab("messages", "聊天", Icons.Outlined.ChatBubbleOutline),
        Tab("profile", "我的", Icons.Outlined.PersonOutline)
    )
    val tabNav = rememberNavController()
    val backStack by tabNav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route ?: "home"
    val matches by vm.matches.collectAsState()
    val unreadTotal = matches.sumOf { it.unreadCount.coerceAtLeast(0) }

    Scaffold(
        containerColor = WarmCream,
        // Only apply bottomBar height via padding; status bars are handled once
        // by each tab screen (statusBarsPadding), avoiding double top insets.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(containerColor = WarmCream) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = {
                            tabNav.navigate(tab.route) {
                                popUpTo(tabNav.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            if (tab.route == "messages" && unreadTotal > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(containerColor = CoralPeach) {
                                            Text(if (unreadTotal > 99) "99+" else unreadTotal.toString())
                                        }
                                    }
                                ) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CoralPeach,
                            selectedTextColor = InkBrown,
                            indicatorColor = CoralPeach.copy(alpha = 0.18f),
                            unselectedIconColor = MutedBrown,
                            unselectedTextColor = MutedBrown
                        )
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = tabNav,
            startDestination = "home",
            modifier = Modifier.padding(padding)
        ) {
            composable("home") {
                HomeScreen(vm = vm, onOpenChat = onOpenChat)
            }
            composable("messages") {
                MessagesScreen(vm = vm, onOpenChat = onOpenChat)
            }
            composable("profile") {
                ProfileScreen(
                    vm = vm,
                    onEditPersona = onEditPersona,
                    onOpenFilters = onOpenFilters,
                    onOpenAiSettings = onOpenAiSettings,
                    onOpenOnline = onOpenOnline,
                    onOpenTerms = onOpenTerms,
                    onOpenPrivacy = onOpenPrivacy,
                    onOpenAccountSecurity = onOpenAccountSecurity,
                    onRedoOnboarding = onRedoOnboarding
                )
            }
        }
    }
}
