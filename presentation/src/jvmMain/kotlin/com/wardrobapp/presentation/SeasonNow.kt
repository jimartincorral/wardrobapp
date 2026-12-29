package com.wardrobapp.presentation

import com.wardrobapp.domain.Season
import com.wardrobapp.domain.hemisphereOfTimeZone
import com.wardrobapp.domain.seasonOfMonth
import java.util.Calendar

/**
 * The season it is where the wardrobe is, which every source here judges it
 * against when nobody has picked one.
 *
 * The one place a clock is read for that. It was read in three, each asking the
 * calendar for its month and none asking where in the world it was, so all three
 * were half a year out south of the equator. The month and the time zone come
 * off the same calendar, so they cannot be about two different places.
 *
 * On the phone that is the phone's time zone. In the Home Assistant app it is
 * the one Home Assistant is set to, which its Supervisor hands every app as `TZ`.
 */
internal fun seasonNow(calendar: Calendar = Calendar.getInstance()): Season =
    seasonOfMonth(calendar.get(Calendar.MONTH), hemisphereOfTimeZone(calendar.timeZone.id))
