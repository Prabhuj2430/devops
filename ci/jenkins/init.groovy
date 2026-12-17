import com.cloudbees.plugins.credentials.CredentialsScope
import com.cloudbees.plugins.credentials.SystemCredentialsProvider
import hudson.model.Node
import hudson.security.FullControlOnceLoggedInAuthorizationStrategy
import hudson.security.HudsonPrivateSecurityRealm
import hudson.slaves.DumbSlave
import hudson.slaves.JNLPLauncher
import hudson.slaves.RetentionStrategy
import jenkins.model.Jenkins
import org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl
import hudson.util.Secret
import org.jenkinsci.plugins.workflow.job.WorkflowJob
import org.jenkinsci.plugins.workflow.cps.CpsScmFlowDefinition
import hudson.plugins.git.GitSCM
import hudson.plugins.git.UserRemoteConfig
import hudson.plugins.git.BranchSpec

def jenkins = Jenkins.get()
jenkins.setNumExecutors(0)
def realm = new HudsonPrivateSecurityRealm(false)
realm.createAccount('admin', System.getenv('JENKINS_ADMIN_PASSWORD'))
jenkins.setSecurityRealm(realm)
def authorization = new FullControlOnceLoggedInAuthorizationStrategy()
authorization.setAllowAnonymousRead(false)
jenkins.setAuthorizationStrategy(authorization)
jenkins.setDisableRememberMe(true)

def node = jenkins.getNode('docker-agent')
if (node == null) {
    node = new DumbSlave('docker-agent', '/home/jenkins/agent', new JNLPLauncher())
    node.setNumExecutors(1)
    node.setLabelString('docker-agent')
    node.setMode(Node.Mode.EXCLUSIVE)
    node.setRetentionStrategy(new RetentionStrategy.Always())
    jenkins.addNode(node)
}
new File('/bootstrap/agent-secret').text = node.toComputer().getJnlpMac()

def store = SystemCredentialsProvider.getInstance().getStore()
def domain = com.cloudbees.plugins.credentials.domains.Domain.global()
def existing = SystemCredentialsProvider.getInstance().getCredentials().find { it.id == 'sonar-token' }
def sonar = new StringCredentialsImpl(CredentialsScope.GLOBAL, 'sonar-token',
        'Local SonarQube analysis token', Secret.fromString(new File('/run/secrets/sonar-token').text.trim()))
if (existing) {
    store.updateCredentials(domain, existing, sonar)
} else {
    store.addCredentials(domain, sonar)
}

def legacyJob = jenkins.getItem('demo-api-cicd')
if (legacyJob != null) {
    legacyJob.setDisabled(true)
}
def job = jenkins.getItem('store-cicd')
if (job == null) {
    job = jenkins.createProject(WorkflowJob, 'store-cicd')
}
def scm = new GitSCM(
        [new UserRemoteConfig('https://github.com/Prabhuj2430/devops.git', null, null, null)],
        [new BranchSpec('*/main')], false, [], null, null, [])
job.setDefinition(new CpsScmFlowDefinition(scm, 'Jenkinsfile'))
job.setDescription('Storefront POC: lint, tests, Sonar, immutable microservice images, dev/test QA and gated pre-prod/prod.')
job.save()
jenkins.save()
