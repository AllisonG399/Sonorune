/**
 * Parses raw Web Scrobbler JSON payloads into provider-specific DTO records with Jackson 3 (ADR
 * 0009). Unknown fields are ignored; unusable payloads throw {@link
 * com.sonorune.infrastructure.webscrobbler.parser.MalformedPayloadException}. The DTOs mirror the
 * JSON shape and carry no meaning; the adapter interprets them.
 */
package com.sonorune.infrastructure.webscrobbler.parser;
