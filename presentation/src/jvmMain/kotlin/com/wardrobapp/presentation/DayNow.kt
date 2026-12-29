package com.wardrobapp.presentation

import java.util.Calendar

/**
 * The day it is, as [TodayScreenModel] wants it: a number that is the same until
 * midnight here. The year is in it so that it is not the same next year either.
 *
 * Calendar rather than LocalDate, which Android only has from version 8 and the
 * app runs on 7.
 */
fun dayNow(calendar: Calendar = Calendar.getInstance()): Int =
    calendar.get(Calendar.YEAR) * 1000 + calendar.get(Calendar.DAY_OF_YEAR)
