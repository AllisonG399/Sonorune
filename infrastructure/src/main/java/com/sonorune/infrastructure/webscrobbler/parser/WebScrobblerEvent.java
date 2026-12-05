package com.sonorune.infrastructure.webscrobbler.parser;

/**
 * One Web Scrobbler webhook request: the top level of the JSON body (ADR 0009).
 *
 * <p>Only the fields Sonorune uses are modelled; all others are ignored. Any field may be {@code
 * null} if Web Scrobbler didn't send it, except {@code eventName}, which the parser requires.
 *
 * @param eventName {@code nowplaying}, {@code scrobble}, {@code paused}, {@code resumedplaying}, or
 *     {@code loved}; never blank
 * @param time when Web Scrobbler sent the request, in epoch <em>milliseconds</em>
 * @param data the song or songs the event is about
 */
public record WebScrobblerEvent(String eventName, Long time, WebScrobblerData data) {}
