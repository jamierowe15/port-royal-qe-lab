// Port Royal QE Lab - Jenkins declarative pipeline (continuous testing)
// Agent needs: JDK 17, Maven, GnuCOBOL (cobc), Python 3, Google Chrome.
pipeline {
    agent any
    options { timestamps(); timeout(time: 30, unit: 'MINUTES'); buildDiscarder(logRotator(numToKeepStr: '20')) }
    parameters {
        string(name: 'TAGS', defaultValue: '', description: 'Optional extra Cucumber tag filter, e.g. @api')
        booleanParam(name: 'RUN_NFR', defaultValue: true, description: 'Run the non-functional stage')
    }
    environment { PR_HOME = "${WORKSPACE}" }
    stages {
        stage('Checkout') {
            steps { checkout scm }
        }
        stage('Build host programs') {
            steps {
                sh 'cobc -x -std=ibm -I host/copybooks -o host/loadlib/ACCTUPD host/cobol/ACCTUPD.cbl'
                sh 'cd java && mvn -B -q compile'
            }
        }
        stage('Unit tests (TDD)') {
            steps { sh 'cd java && mvn -B test -Dtest="com.portroyal.unit.*Test" -Dsurefire.failIfNoSpecifiedTests=false' }
            post { always { junit 'java/target/surefire-reports/TEST-com.portroyal.unit.*.xml' } }
        }
        stage('Functional BDD - mainframe, DB2, IMS, API, host') {
            steps {
                sh '''cd java && mvn -B test -Dtest=RunCucumberTest -DtestFailureIgnore=true \
                      -Dcucumber.filter.tags="not @nfr${TAGS:+ and $TAGS}" \
                   && cp target/cucumber.json target/cucumber-functional.json'''
            }
        }
        stage('Non-functional - performance, readiness, accessibility, security') {
            when { expression { params.RUN_NFR } }
            steps {
                sh '''cd java && mvn -B test -Dtest=RunCucumberTest -DtestFailureIgnore=true \
                      -Dcucumber.filter.tags="@nfr" \
                   && cp target/cucumber.json target/cucumber-nfr.json && rm -f target/cucumber.json'''
            }
        }
        stage('Traceability and quality gate') {
            steps {
                sh 'python3 tools/llm_test_designer.py US-04 --offline'
                sh 'python3 tools/rtm.py'
                sh 'python3 tools/checklist.py'
            }
        }
    }
    post {
        always {
            archiveArtifacts artifacts: 'target/**, java/target/cucumber*.json, java/target/cucumber-report.html, java/target/defects/**, host/sysout/**', allowEmptyArchive: true
            junit testResults: 'java/target/cucumber-junit.xml', allowEmptyResults: true
        }
    }
}
