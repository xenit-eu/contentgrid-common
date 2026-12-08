package com.contentgrid.common.logging;

import ch.qos.logback.core.boolex.PropertyConditionBase;
import org.springframework.core.env.Environment;

/** Checks Spring Boot's console switch when loading the packaged Logback configuration. */
public final class ConsoleLoggingDisabledCondition extends PropertyConditionBase {

    @Override
    public boolean evaluate() {
        return getContext().getObject(Environment.class.getName()) instanceof Environment environment
                && Boolean.FALSE.equals(environment.getProperty("logging.console.enabled", Boolean.class));
    }
}
