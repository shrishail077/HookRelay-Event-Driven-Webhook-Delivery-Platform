pipeline {
    agent any

    tools {
        maven 'Maven-3.9'
        jdk 'JDK-17'
    }

    options {
        timestamps()
        disableConcurrentBuilds()
    }

    stages {
        stage('Source Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Maven Compilation') {
            steps {
                sh 'mvn -B clean compile test-compile'
            }
        }

        stage('Unit & Integration Testing') {
            steps {
                sh 'mvn -B test'
            }
            post {
                always {
                    junit '**/target/surefire-reports/*.xml'
                }
            }
        }

        stage('Packaging') {
            steps {
                sh 'mvn -B package -DskipTests'
            }
            post {
                success {
                    archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
                }
            }
        }
    }

    post {
        failure {
            echo 'HookRelay CI pipeline failed. Check test reports and build logs.'
        }
        success {
            echo 'HookRelay CI pipeline completed successfully.'
        }
    }
}
