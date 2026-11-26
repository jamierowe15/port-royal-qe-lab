package com.portroyal.runners;

import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

/**
 * JUnit Platform suite that runs every feature under src/test/resources/features.
 * Narrow the run with tags:  mvn verify -Dcucumber.filter.tags="@api"  or  -Dcucumber.filter.tags="@mainframe and not @nfr"
 */
@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("features")
public class RunCucumberTest {
}
