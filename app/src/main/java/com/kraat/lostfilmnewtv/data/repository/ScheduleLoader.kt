package com.kraat.lostfilmnewtv.data.repository

import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R
import com.kraat.lostfilmnewtv.data.network.LostFilmHttpClient
import com.kraat.lostfilmnewtv.data.parser.LostFilmScheduleParser
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class ScheduleLoader(
    private val strings: AppStrings,
    private val httpClient: LostFilmHttpClient,
    private val anonymousHttpClient: LostFilmHttpClient,
    private val scheduleParser: LostFilmScheduleParser,
    private val hasAuthenticatedSession: suspend () -> Boolean,
) {
    suspend fun loadSchedule(favoritesOnly: Boolean): ScheduleResult {
        return try {
            val html = if (favoritesOnly) {
                if (!hasAuthenticatedSession()) {
                    return ScheduleResult.Error(
                        strings[R.string.schedule_login],
                    )
                }
                httpClient.fetchAccountPage("/schedule/my_1/type_0")
            } else {
                anonymousHttpClient.fetchSchedulePage()
            }
            val schedule = withContext(Dispatchers.Default) {
                scheduleParser.parse(html)
            }
            ScheduleResult.Success(schedule)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: IOException) {
            ScheduleResult.Error(strings.loadError(exception, R.string.schedule_failed))
        } catch (exception: IllegalStateException) {
            ScheduleResult.Error(strings.loadError(exception, R.string.schedule_failed))
        }
    }
}
