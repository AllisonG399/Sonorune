/**
 * Local HTTP receiver for Web Scrobbler webhooks.
 *
 * <p>Binds to 127.0.0.1 only, enforces size limits and timeouts, and acknowledges requests
 * promptly before handing them off for processing.
 */
package com.sonorune.infrastructure.webscrobbler.receiver;
