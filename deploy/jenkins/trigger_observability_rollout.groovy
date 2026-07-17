import hudson.model.BooleanParameterValue
import hudson.model.Cause
import hudson.model.CauseAction
import hudson.model.ParametersAction
import hudson.model.StringParameterValue
import jenkins.model.Jenkins

def marker = new File('/var/jenkins_home/kakeibo-observability-rollout.trigger')
if (!marker.exists()) {
    return
}

def request = marker.getText('UTF-8').trim()
def jobName
def parameters

switch (request) {
    case 'app':
        jobName = 'kakeibo-prod-deploy'
        parameters = [
            new StringParameterValue('IMAGE_TAG', 'latest'),
            new BooleanParameterValue('DRY_RUN', false),
        ]
        break
    case 'observability':
        jobName = 'kakeibo-prod-observability-deploy'
        parameters = [new StringParameterValue('ACTION', 'deploy')]
        break
    case 'observability-status':
        jobName = 'kakeibo-prod-observability-deploy'
        parameters = [new StringParameterValue('ACTION', 'status')]
        break
    case 'observability-restart':
        jobName = 'kakeibo-prod-observability-deploy'
        parameters = [new StringParameterValue('ACTION', 'restart')]
        break
    default:
        throw new IllegalArgumentException("Unsupported rollout marker: ${request}")
}

def job = Jenkins.get().getItemByFullName(jobName)
if (job == null) {
    throw new IllegalStateException("Jenkins job not found: ${jobName}")
}

def queued = job.scheduleBuild2(
    0,
    new CauseAction(new Cause.UserIdCause()),
    new ParametersAction(parameters)
)
if (queued == null) {
    throw new IllegalStateException("Jenkins rejected schedule request for ${jobName}")
}
if (!marker.delete()) {
    throw new IllegalStateException("Scheduled ${jobName}, but could not remove rollout marker")
}

println("Scheduled ${jobName} from rollout marker ${request}")
