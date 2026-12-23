package com.opsmate.appdatasource;

import com.opsmate.common.ErrorStats;
import com.opsmate.tenantregistry.AppRegistration;

import java.time.Duration;

/**
 * SPI for anything that can tell us how many errors an app had recently.
 * Add GitHub / Cloud Foundry / etc. by implementing this and returning a unique name()
 * that matches an entry in app_registration.sources.
 */
public interface LogSourceConnector {

    String name();

    ErrorStats fetch(AppRegistration app, Duration window);
}
