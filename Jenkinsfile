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
        STORE_SERVICES = 'apps/store-services'
        STORE_WEB = 'apps/store-web'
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
                    env.RELEASE_VERSION = "0.2.${env.BUILD_NUMBER}-${env.GIT_COMMIT.take(8)}"
                    currentBuild.description = env.RELEASE_VERSION
                }
                sh 'mkdir -p reports'
            }
        }
        stage('Install web dependencies') {
            steps {
                sh 'npm ci --prefix "$STORE_WEB" --cache "$HOME/.npm"'
            }
        }
        stage('Lint') {
            steps {
                sh '''
                    mvn -B -q -f "$STORE_SERVICES/pom.xml" validate
                    npm run lint --prefix "$STORE_WEB"
                '''
            }
        }
        stage('Unit and API tests + coverage') {
            steps {
                sh '''
                    mvn -B -q -f "$STORE_SERVICES/pom.xml" \
                      -Drevision="$RELEASE_VERSION" clean verify
                    npm test --prefix "$STORE_WEB" -- --run
                '''
            }
            post {
                always {
                    junit 'apps/store-services/**/target/surefire-reports/*.xml'
                    archiveArtifacts artifacts: 'apps/store-services/**/target/site/jacoco/**,apps/store-web/coverage/**', allowEmptyArchive: true
                }
            }
        }
        stage('Sonar analysis and quality gate') {
            steps {
                withCredentials([string(credentialsId: 'sonar-token', variable: 'SONAR_TOKEN')]) {
                    sh '''
                        mvn -B -q -f "$STORE_SERVICES/pom.xml" \
                          -Drevision="$RELEASE_VERSION" \
                          org.sonarsource.scanner.maven:sonar-maven-plugin:5.3.0.6276:sonar \
                          -Dsonar.projectKey=devops-poc-store \
                          -Dsonar.host.url="$SONAR_HOST_URL" \
                          -Dsonar.coverage.exclusions='**/*Application.java' \
                          -Dsonar.qualitygate.wait=true \
                          -Dsonar.qualitygate.timeout=300
                    '''
                }
            }
        }
        stage('Build and publish once') {
            steps {
                sh '''
                    #!/bin/bash
                    set -euo pipefail
                    for service in identity catalog cart checkout; do
                      image="localhost:5001/store-${service}:$RELEASE_VERSION"
                      docker build \
                        --file "$STORE_SERVICES/Dockerfile" \
                        --build-arg "SERVICE=$service" \
                        --build-arg "APP_VERSION=$RELEASE_VERSION" \
                        --tag "$image" .
                      docker push "$image"
                    done
                    image="localhost:5001/store-web:$RELEASE_VERSION"
                    docker build --file "$STORE_WEB/Dockerfile" --tag "$image" "$STORE_WEB"
                    docker push "$image"
                '''
                script {
                    def images = [:]
                    ['identity', 'catalog', 'cart', 'checkout', 'web'].each { service ->
                        def repository = "localhost:5001/store-${service}"
                        def tag = "${repository}:${env.RELEASE_VERSION}"
                        def digest = sh(
                            script: "docker image inspect '${tag}' --format '{{index .RepoDigests 0}}'",
                            returnStdout: true
                        ).trim()
                        if (!digest.startsWith("${repository}@sha256:")) {
                            error("Published image for ${service} did not resolve to the expected registry digest")
                        }
                        images["store-${service}"] = digest
                    }
                    writeFile file: 'reports/store-images.json',
                        text: groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(images)) + '\n'
                    env.STORE_IMAGES_MANIFEST = "${env.WORKSPACE}/reports/store-images.json"
                }
                sh 'printf "%s\\n" "$RELEASE_VERSION" > reports/release.txt'
            }
        }
        stage('Deploy dev + smoke QA') {
            steps {
                sh 'bash ci/deploy-store.sh dev "$RELEASE_VERSION" "$STORE_IMAGES_MANIFEST"'
                sh 'bash ci/qa-store.sh dev "$RELEASE_VERSION"'
            }
        }
        stage('Deploy test + automated QA') {
            steps {
                sh 'bash ci/deploy-store.sh test "$RELEASE_VERSION" "$STORE_IMAGES_MANIFEST"'
                sh 'bash ci/qa-store.sh test "$RELEASE_VERSION"'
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
                sh 'bash ci/deploy-store.sh pre-prod "$RELEASE_VERSION" "$STORE_IMAGES_MANIFEST"'
                sh 'bash ci/qa-store.sh pre-prod "$RELEASE_VERSION"'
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
                sh 'bash ci/deploy-store.sh prod "$RELEASE_VERSION" "$STORE_IMAGES_MANIFEST"'
                sh 'bash ci/qa-store.sh prod "$RELEASE_VERSION"'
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
