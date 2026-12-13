/*
 * Kiwix Android
 * Copyright (c) 2019 Kiwix <android.kiwix.org>
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 */

package org.kiwix.kiwixmobile.language.viewmodel

import android.app.Application
import android.content.res.Configuration
import android.os.LocaleList
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.kiwix.kiwixmobile.core.R
import org.kiwix.kiwixmobile.core.base.SideEffect
import org.kiwix.kiwixmobile.core.utils.datastore.KiwixDataStore
import org.kiwix.kiwixmobile.core.zim_manager.ConnectivityObserver
import org.kiwix.kiwixmobile.core.zim_manager.Language
import org.kiwix.kiwixmobile.core.zim_manager.NetworkState
import org.kiwix.kiwixmobile.language.composables.LanguageListItem
import org.kiwix.kiwixmobile.language.helper.ObserveLanguages
import org.kiwix.kiwixmobile.language.viewmodel.State.Loading
import org.kiwix.sharedFunctions.MainDispatcherRule
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class LanguageViewModelTest {
  @RegisterExtension
  @JvmField
  val mainDispatcherRule = MainDispatcherRule()
  private val application: Application = mockk(relaxed = true)
  private val kiwixDataStore: KiwixDataStore = mockk()
  private val observeLanguages: ObserveLanguages = mockk()
  private val connectivityObserver: ConnectivityObserver = mockk()
  private val networkStates = MutableStateFlow(NetworkState.NOT_CONNECTED)
  private lateinit var languageViewModel: LanguageViewModel

  private fun createViewModel() {
    languageViewModel =
      LanguageViewModel(
        application,
        kiwixDataStore,
        observeLanguages,
        connectivityObserver
      )
  }

  private fun createLanguage(
    code: String = "eng",
    active: Boolean = true,
    occurrences: Int = 10,
    id: Long = 1
  ): Language =
    Language(
      languageCode = code,
      active = active,
      occurrencesOfLanguage = occurrences,
      id = id
    )

  @BeforeEach
  fun init() {
    every { connectivityObserver.register() } just Runs
    every { connectivityObserver.unregister() } just Runs
    every { connectivityObserver.networkStates } returns networkStates
    every { kiwixDataStore.prefLanguage } returns MutableStateFlow("")
    every { kiwixDataStore.selectedOnlineContentLanguage } returns MutableStateFlow("eng")
    val configuration = Configuration()
    configuration.setLocales(LocaleList(Locale.ENGLISH))
    every { application.resources.configuration } returns configuration
  }

  @Test
  fun `unregisters connectivity callback in onCleared`() {
    coEvery {
      observeLanguages(any(), any(), any())
    } returns ObserveLanguages.Result.Success(emptyList())
    createViewModel()
    languageViewModel.onClearedExposed()
    verify {
      connectivityObserver.unregister()
    }
  }

  @Nested
  inner class Init {
    @Test
    fun whenObserveLanguagesReturnsSuccess_returnsContent() = runTest {
      val english = createLanguage()
      coEvery {
        observeLanguages(any(), any(), any())
      } returns ObserveLanguages.Result.Success(listOf(english))

      createViewModel()
      advanceUntilIdle()

      val expected = State.Content(listOf(english))
      assertEquals(expected, languageViewModel.state.value)
    }

    @Test
    fun whenSelectedOnlineContentLanguageIsEmpty_selectsDefaultAppLanguage() = runTest {
      every { kiwixDataStore.selectedOnlineContentLanguage } returns MutableStateFlow("")
      val allLanguages =
        Language(
          id = 0L,
          active = false,
          occurencesOfLanguage = 100,
          language = "All",
          languageLocalized = "All",
          languageCode = "",
          languageCodeISO2 = ""
        )
      val english = Language("eng", active = false, occurrencesOfLanguage = 50, id = 1)
      val french = Language("fra", active = false, occurrencesOfLanguage = 30, id = 2)
      coEvery {
        observeLanguages(any(), any(), any())
      } returns ObserveLanguages.Result.Success(listOf(allLanguages, english, french))

      createViewModel()
      advanceUntilIdle()

      val content = languageViewModel.state.value as State.Content
      val activeLanguages = content.items.filter { it.active }
      assertThat(activeLanguages).hasSize(1)
      assertThat(activeLanguages.first().languageCode).isEqualTo("eng")
    }

    @Test
    fun whenSelectedOnlineContentLanguageIsEmpty_selectsAllDeviceLanguagesInPriorityOrder() =
      runTest {
        every { kiwixDataStore.selectedOnlineContentLanguage } returns MutableStateFlow("")
        val configuration = mockk<Configuration>()
        val localeList = mockk<LocaleList>()
        val deviceLocales = listOf(Locale.GERMAN, Locale.ENGLISH, Locale.FRENCH)
        every { localeList.size() } returns deviceLocales.size
        deviceLocales.forEachIndexed { index, locale ->
          every { localeList[index] } returns locale
        }
        every { configuration.locales } returns localeList
        every { application.resources.configuration } returns configuration

        val english = Language("eng", active = false, occurrencesOfLanguage = 50, id = 1)
        val french = Language("fra", active = false, occurrencesOfLanguage = 30, id = 2)
        val german = Language("deu", active = false, occurrencesOfLanguage = 40, id = 3)
        val spanish = Language("spa", active = false, occurrencesOfLanguage = 20, id = 4)
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(listOf(english, french, german, spanish))

        createViewModel()
        advanceUntilIdle()

        val content = languageViewModel.state.value as State.Content
        val activeCodes = content.items.filter { it.active }.map { it.languageCode }
        assertThat(activeCodes).containsExactlyInAnyOrder("eng", "fra", "deu")
        assertThat(content.selectedLanguageOrder).containsExactly("deu", "eng", "fra")
      }

    @Test
    fun whenObserveLanguagesReturnsBlankLanguageCode_filtersItOut() = runTest {
      val blankLanguage = createLanguage(code = "")
      val english = createLanguage()
      coEvery {
        observeLanguages(any(), any(), any())
      } returns ObserveLanguages.Result.Success(listOf(blankLanguage, english))

      createViewModel()
      advanceUntilIdle()

      val content = languageViewModel.state.value as State.Content
      assertThat(content.items).hasSize(1)
      assertThat(content.items.first().languageCode).isEqualTo("eng")
    }

    @Test
    fun whenObserveLanguagesReturnsError_returnsError() = runTest {
      coEvery {
        observeLanguages(any(), any(), any())
      } returns ObserveLanguages.Result.Error("No network connection")

      createViewModel()
      advanceUntilIdle()

      assertEquals(
        State.Error("No network connection"),
        languageViewModel.state.value
      )
    }

    @Test
    fun whenNotConnected_passesOfflineMessageAsErrorNoNetwork() = runTest {
      networkStates.value = NetworkState.NOT_CONNECTED
      every { application.getString(R.string.action_load_languages) } returns
        "load the list of languages"
      every {
        application.getString(
          R.string.offline_feature_blocked_message,
          "load the list of languages"
        )
      } returns "offline message"
      val errorNoNetworkSlot = slot<String>()
      coEvery {
        observeLanguages(any(), capture(errorNoNetworkSlot), any())
      } returns ObserveLanguages.Result.Success(emptyList())

      createViewModel()
      advanceUntilIdle()

      assertEquals("offline message", errorNoNetworkSlot.captured)
    }

    @Test
    fun whenAirplaneModeOn_passesAirplaneModeMessageAsErrorNoNetwork() = runTest {
      networkStates.value = NetworkState.AIRPLANE_MODE
      every { application.getString(R.string.action_load_languages) } returns
        "load the list of languages"
      every {
        application.getString(
          R.string.airplane_mode_feature_blocked_message,
          "load the list of languages"
        )
      } returns "airplane mode message"
      val errorNoNetworkSlot = slot<String>()
      coEvery {
        observeLanguages(any(), capture(errorNoNetworkSlot), any())
      } returns ObserveLanguages.Result.Success(emptyList())

      createViewModel()
      advanceUntilIdle()

      assertEquals("airplane mode message", errorNoNetworkSlot.captured)
    }
  }

  @Nested
  inner class ObserveActions {
    @Nested
    inner class ActionError {
      @Test
      fun whenErrorAction_returnsErrorMessage() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()

        languageViewModel.actions.emit(
          Action.Error("No internet connection")
        )

        advanceUntilIdle()

        assertEquals(
          State.Error("No internet connection"),
          languageViewModel.state.value
        )
      }
    }

    @Nested
    inner class ActionUpdateLanguages {
      @Test
      fun whenStateLoading_returnsContent() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        languageViewModel.state.value = Loading

        val english = createLanguage()

        languageViewModel.actions.emit(
          Action.UpdateLanguages(
            listOf(english)
          )
        )

        advanceUntilIdle()

        assertEquals(
          State.Content(
            listOf(english)
          ),
          languageViewModel.state.value
        )
      }

      @Test
      fun whenStateNotLoading_returnsCurrentState() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        languageViewModel.state.value = Loading

        languageViewModel.state.value =
          State.Error("Error")

        languageViewModel.actions.emit(
          Action.UpdateLanguages(
            listOf(createLanguage())
          )
        )

        advanceUntilIdle()

        assertEquals(
          State.Error("Error"),
          languageViewModel.state.value
        )
      }
    }

    @Nested
    inner class ActionFilter {
      @Test
      fun whenStateNotContent_returnsCurrentState() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        languageViewModel.state.value = Loading

        languageViewModel.actions.emit(
          Action.Filter("eng")
        )

        advanceUntilIdle()

        assertEquals(
          Loading,
          languageViewModel.state.value
        )
      }

      @Test
      fun whenStateContent_returnsFilteredContent() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()

        val english =
          createLanguage(
            code = "eng"
          )

        val french =
          createLanguage(
            code = "fr",
            active = false,
            id = 2
          )

        languageViewModel.state.value = State.Content(listOf(english, french))

        languageViewModel.actions.emit(Action.Filter("eng"))

        advanceUntilIdle()

        val content = languageViewModel.state.value as State.Content

        assertEquals(
          "eng",
          content.filter
        )

        assertEquals(
          2,
          content.items.size
        )

        assertEquals(
          4,
          content.viewItems.size
        )
      }
    }

    @Nested
    inner class ActionSelect {
      @Test
      fun whenInactiveLanguageSelected_preservesFilter() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        val english = createLanguage(code = "eng", active = true)
        val french = createLanguage(code = "fr", active = false, id = 2)

        languageViewModel.state.value =
          State.Content(listOf(english, french), filter = "fr")

        languageViewModel.actions.emit(
          Action.Select(LanguageListItem.LanguageItem(french))
        )

        advanceUntilIdle()

        val content = languageViewModel.state.value as State.Content
        assertEquals("fr", content.filter)
      }

      @Test
      fun whenStateNotContent_returnsCurrentState() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        languageViewModel.state.value = Loading

        languageViewModel.actions.emit(
          Action.Select(
            LanguageListItem.LanguageItem(
              createLanguage()
            )
          )
        )

        advanceUntilIdle()

        assertEquals(
          Loading,
          languageViewModel.state.value
        )
      }

      @Test
      fun whenStateContent_updatesSelectedLanguage() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        val english =
          createLanguage(
            code = "eng",
            active = true
          )

        val french =
          createLanguage(
            code = "fr",
            active = false,
            id = 2
          )

        languageViewModel.state.value =
          State.Content(listOf(english, french))

        languageViewModel.actions.emit(
          Action.Select(LanguageListItem.LanguageItem(french))
        )

        advanceUntilIdle()

        val content =
          languageViewModel.state.value as State.Content

        val updatedEnglish =
          content.items.first {
            it.languageCode == english.languageCode
          }

        val updatedFrench =
          content.items.first {
            it.languageCode == french.languageCode
          }

        assertTrue(
          updatedEnglish.active
        )

        assertTrue(
          updatedFrench.active
        )
      }
    }

    @Nested
    inner class ActionMoveUp {
      @Test
      fun whenStateContent_movesLanguageUp() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        val lang1 = createLanguage(code = "deu", active = true, id = 1)
        val lang2 = createLanguage(code = "ita", active = true, id = 2)
        languageViewModel.state.value = State.Content(
          listOf(lang1, lang2),
          selectedLanguageOrder = listOf("deu", "ita")
        )

        languageViewModel.actions.emit(
          Action.MoveUp(LanguageListItem.LanguageItem(lang2))
        )
        advanceUntilIdle()

        val content = languageViewModel.state.value as State.Content
        assertThat(content.selectedLanguageOrder).containsExactly("ita", "deu")
      }
    }

    @Nested
    inner class ActionMoveDown {
      @Test
      fun whenStateContent_movesLanguageDown() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        val lang1 = createLanguage(code = "deu", active = true, id = 1)
        val lang2 = createLanguage(code = "ita", active = true, id = 2)
        languageViewModel.state.value = State.Content(
          listOf(lang1, lang2),
          selectedLanguageOrder = listOf("deu", "ita")
        )

        languageViewModel.actions.emit(
          Action.MoveDown(LanguageListItem.LanguageItem(lang1))
        )
        advanceUntilIdle()

        val content = languageViewModel.state.value as State.Content
        assertThat(content.selectedLanguageOrder).containsExactly("ita", "deu")
      }
    }

    @Nested
    inner class ActionCancel {
      @Test
      fun whenStateNotContent_returnsCurrentState() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        languageViewModel.state.value = Loading

        languageViewModel.actions.emit(Action.Cancel)

        advanceUntilIdle()

        assertEquals(
          Loading,
          languageViewModel.state.value
        )
      }

      @Test
      fun whenStateContent_emitsCancelSideEffect() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        languageViewModel.state.value = State.Content(listOf(createLanguage()))

        var sideEffect: SideEffect<*>? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
          languageViewModel.effects.collect {
            sideEffect = it
          }
        }

        languageViewModel.actions.emit(Action.Cancel)
        advanceUntilIdle()

        assertThat(sideEffect).isNotNull
        collectJob.cancel()
      }
    }

    @Nested
    inner class ActionSave {
      @Test
      fun whenStateNotContent_returnsCurrentState() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        languageViewModel.state.value = Loading

        languageViewModel.actions.emit(Action.Save)

        advanceUntilIdle()

        assertEquals(
          Loading,
          languageViewModel.state.value
        )
      }

      @Test
      fun whenStateContent_returnsSavingAndEmitsSideEffect() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        val english = createLanguage(code = "eng", active = true)
        val french = createLanguage(code = "fr", active = false, id = 2)
        languageViewModel.state.value = State.Content(listOf(english, french))

        var sideEffect: SideEffect<*>? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
          languageViewModel.effects.collect {
            sideEffect = it
          }
        }

        languageViewModel.setOnFinishCallback { }
        languageViewModel.actions.emit(Action.Save)
        advanceUntilIdle()

        assertEquals(
          State.Saving,
          languageViewModel.state.value
        )

        assertThat(sideEffect).isInstanceOf(SaveLanguagesAndFinish::class.java)
        val saveEffect = sideEffect as SaveLanguagesAndFinish
        assertThat(saveEffect.languages.map { it.languageCode }).containsExactly("eng")

        collectJob.cancel()
      }

      @Test
      fun whenStateContent_savesLanguagesInSelectedOrder() = runTest {
        coEvery {
          observeLanguages(any(), any(), any())
        } returns ObserveLanguages.Result.Success(emptyList())
        createViewModel()
        advanceUntilIdle()
        val german = createLanguage(code = "deu", active = true, id = 1)
        val italian = createLanguage(code = "ita", active = true, id = 2)
        val content = State.Content(
          listOf(german, italian),
          selectedLanguageOrder = listOf("ita", "deu")
        )
        languageViewModel.state.value = content

        var sideEffect: SideEffect<*>? = null
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
          languageViewModel.effects.collect { sideEffect = it }
        }

        languageViewModel.setOnFinishCallback { }
        languageViewModel.actions.emit(Action.Save)
        advanceUntilIdle()

        val saveEffect = sideEffect as SaveLanguagesAndFinish
        assertThat(saveEffect.languages.map { it.languageCode }).containsExactly("ita", "deu")

        collectJob.cancel()
      }
    }
  }
}
