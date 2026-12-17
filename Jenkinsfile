pipeline {
    agent { label 'docker-agent' }
    options {
        disableConcurrentBuilds()
        skipDefaultCheckout(true)
        timestamps()
        buildDiscarder(logRotator(numToKeepStr: '15'))
        timeout(time: 4, unit: 'HOURS')
    }
    triggers {
        pollSCM('H/2 * * * *')
    }
    environment {
        KUBECONFIG = '/run/kube/config'
        SONAR_HOST_URL = 'http://sonar:9000'
        APP_DIR = 'apps/demo-api'
    }
    stages {
        stage('Checkout') {
            steps {
                deleteDir()
                script {
                    def revision = checkout scm
                    env.GIT_COMMIT = revision.GIT_COMMIT
                }
            }
        }
        stage('Release identity') {
            steps {
                script {
                    env.RELEASE_VERSION = "0.1.${env.BUILD_NUMBER}-${env.GIT_COMMIT.take(8)}"
                    env.IMAGE_TAG = "localhost:5001/demo-api:${env.RELEASE_VERSION}"
                    currentBuild.description = env.RELEASE_VERSION
                }
                sh 'mkdir -p reports'
            }
        }
        stage('Lint') {
            steps {
                sh 'mvn -B -q -f "$APP_DIR/pom.xml" validate'
            }
        }
        stage('Unit and API tests + coverage') {
            steps {
                sh 'mvn -B -q -f "$APP_DIR/pom.xml" -Drevision="$RELEASE_VERSION" clean verify'
            }
            post {
                always {
                    junit 'apps/demo-api/target/surefire-reports/*.xml'
                    archiveArtifacts artifacts: 'apps/demo-api/target/site/jacoco/**', allowEmptyArchive: true
                }
            }
        }
        stage('Sonar analysis and quality gate') {
            steps {
                withCredentials([string(credentialsId: 'sonar-token', variable: 'SONAR_TOKEN')]) {
                    sh '''
                        mvn -B -q -f "$APP_DIR/pom.xml" \
                          -Drevision="$RELEASE_VERSION" \
                          org.sonarsource.scanner.maven:sonar-maven-plugin:5.3.0.6276:sonar \
                          -Dsonar.projectKey=devops-poc-demo-api \
                          -Dsonar.host.url="$SONAR_HOST_URL" \
                          -Dsonar.qualitygate.wait=true \
                          -Dsonar.qualitygate.timeout=300
                    '''
                }
            }
        }
        stage('Build and publish once') {
            steps {
                sh '''
                    docker build --build-arg APP_VERSION="$RELEASE_VERSION" \
                      -t "$IMAGE_TAG" "$APP_DIR"
                    docker push "$IMAGE_TAG"
                '''
                script {
                    env.RELEASE_IMAGE = sh(
                        script: 'docker image inspect "$IMAGE_TAG" --format \'{{index .RepoDigests 0}}\'',
                        returnStdout: true
                    ).trim()
                    if (!env.RELEASE_IMAGE.startsWith('localhost:5001/demo-api@sha256:')) {
                        error('Published image did not resolve to the expected registry digest')
                    }
                }
                sh 'printf "%s\\n" "$RELEASE_VERSION" "$RELEASE_IMAGE" > reports/release.txt'
            }
        }
        stage('Deploy dev + smoke QA') {
            steps {
                sh 'bash ci/deploy.sh dev "$RELEASE_IMAGE" "$RELEASE_VERSION"'
                sh 'bash ci/qa.sh dev "$RELEASE_VERSION"'
            }
        }
        stage('Deploy test + automated QA') {
            steps {
                sh 'bash ci/deploy.sh test "$RELEASE_IMAGE" "$RELEASE_VERSION"'
                sh 'bash ci/qa.sh test "$RELEASE_VERSION"'
            }
        }
        stage('Approve pre-prod') {
            steps {
                timeout(time: 60, unit: 'MINUTES') {
                    input message: "Promote ${env.RELEASE_VERSION} to pre-prod?", ok: 'Promote', submitter: 'admin'
                }
            }
        }
        stage('Deploy pre-prod + QA') {
            steps {
                sh 'bash ci/deploy.sh pre-prod "$RELEASE_IMAGE" "$RELEASE_VERSION"'
                sh 'bash ci/qa.sh pre-prod "$RELEASE_VERSION"'
            }
        }
        stage('Approve prod') {
            steps {
                timeout(time: 60, unit: 'MINUTES') {
                    input message: "Release ${env.RELEASE_VERSION} to local prod?", ok: 'Release', submitter: 'admin'
                }
            }
        }
        stage('Deploy prod + smoke QA') {
            steps {
                sh 'bash ci/deploy.sh prod "$RELEASE_IMAGE" "$RELEASE_VERSION"'
                sh 'bash ci/qa.sh prod "$RELEASE_VERSION"'
            }
        }
    }
    post {
        always {
            junit testResults: 'reports/qa-*.xml', allowEmptyResults: true
            archiveArtifacts artifacts: 'reports/**', allowEmptyArchive: true
        }
    }
}
