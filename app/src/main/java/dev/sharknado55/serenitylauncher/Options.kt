package dev.sharknado55.serenitylauncher

/**
 * What can be changed on a widget's own page, and what it is until then. A switch is 0 or 1, a choice counts its answers from 0.
 * The names are saved, on the phone and in setups.
 */
enum class Option(val first: Int) {
    /** Small, normal or large words. */
    Text(1),
    Title(1), Count(1), Add(1),
    /** To-do list: the one thing, which Focus shows as well. */
    One(1),
    Events(1), AllDay(1), Times(1), Tasks(0),
    /** How far the calendar looks ahead, see [AHEAD]. */
    Days(2),
    Alarm(1), Accent(0), Icon(1), Full(0), Centred(0), Litres(1),
    /** Focus timer: the task under it, and whether a tap starts it at once, see [LENGTHS]. */
    Task(1), Start(0),
    Ticked(1),
    /** Below 0 it depends on the widget's size. */
    Date(-1), Weeks(0),
    Number(1), Names(1), Newest(0),
    Whole(0), Round(0), Degrees(1), Letters(1),
    Hours(1), Week(1), Rain(1),
    /** How many of the other tasks Focus shows. 0 is as many as suit it. */
    Most(0)
}

val AHEAD = listOf(1, 3, 7, 14)
val LENGTHS = listOf(0, 15, 25, 45)

operator fun Item.get(option: Option) = calm.store.option(id, option)
operator fun Item.set(option: Option, value: Int) = calm.store.setOption(id, option, value)
fun Item.has(option: Option) = this[option] != 0
