/*
 * The MIT License
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package jp.ikedam.jenkins.plugins.extensible_choice_parameter;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import hudson.model.ParametersAction;
import hudson.model.ParametersDefinitionProperty;
import hudson.model.Result;
import hudson.model.StringParameterValue;
import java.util.List;
import jenkins.model.Jenkins;
import jp.ikedam.jenkins.plugins.extensible_choice_parameter.AddEditedChoiceListProvider.WhenToAdd;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class AddEditedValuePipelineTest {

    private static GlobalTextareaChoiceListProvider.DescriptorImpl getGlobalDescriptor() {
        return Jenkins.get().getDescriptorByType(GlobalTextareaChoiceListProvider.DescriptorImpl.class);
    }

    private WorkflowRun runPipelineWithValue(WorkflowJob job, String script, String paramName, String value)
            throws Exception {
        job.setDefinition(new CpsFlowDefinition(script, true));
        job.save();
        WorkflowRun run = job.scheduleBuild2(0, new ParametersAction(new StringParameterValue(paramName, value)))
                .get();
        return run;
    }

    @Test
    void testGlobalChoiceAddEditedValueOnPipelineTriggered(JenkinsRule j) throws Exception {
        GlobalTextareaChoiceListProvider.DescriptorImpl descriptor = getGlobalDescriptor();
        descriptor.setChoiceListEntryList(
                List.of(new GlobalTextareaChoiceListEntry("regions", "us-east-1\nus-west-2", true)));
        descriptor.save();

        WorkflowJob job = j.createProject(WorkflowJob.class, "pipeline-global-triggered");
        GlobalTextareaChoiceListProvider provider =
                new GlobalTextareaChoiceListProvider("regions", null, true, WhenToAdd.Triggered);
        job.addProperty(new ParametersDefinitionProperty(
                new ExtensibleChoiceParameterDefinition("REGION", provider, true, "")));

        WorkflowRun run = runPipelineWithValue(job, "echo 'ok'", "REGION", "eu-central-1");
        j.assertBuildStatus(Result.SUCCESS, run);

        assertThat(descriptor.getChoiceList("regions"), contains("us-east-1", "us-west-2", "eu-central-1"));

        // Verify persisted to XML on disk
        GlobalTextareaChoiceListProvider.DescriptorImpl reloaded =
                new GlobalTextareaChoiceListProvider.DescriptorImpl();
        assertThat(reloaded.getChoiceList("regions"), contains("us-east-1", "us-west-2", "eu-central-1"));
    }

    @Test
    void testGlobalChoiceAddEditedValueOnPipelineCompletedStable(JenkinsRule j) throws Exception {
        GlobalTextareaChoiceListProvider.DescriptorImpl descriptor = getGlobalDescriptor();
        descriptor.setChoiceListEntryList(List.of(new GlobalTextareaChoiceListEntry("envs", "dev\nstaging", true)));
        descriptor.save();

        WorkflowJob job = j.createProject(WorkflowJob.class, "pipeline-global-stable");
        GlobalTextareaChoiceListProvider provider =
                new GlobalTextareaChoiceListProvider("envs", null, true, WhenToAdd.CompletedStable);
        job.addProperty(
                new ParametersDefinitionProperty(new ExtensibleChoiceParameterDefinition("ENV", provider, true, "")));

        // Failure should NOT add edited value
        WorkflowRun failed = runPipelineWithValue(job, "error 'boom'", "ENV", "failed-env");
        j.assertBuildStatus(Result.FAILURE, failed);
        assertThat(descriptor.getChoiceList("envs"), not(hasItem("failed-env")));

        // Unstable should NOT add edited value
        WorkflowRun unstable = runPipelineWithValue(job, "currentBuild.result = 'UNSTABLE'", "ENV", "unstable-env");
        j.assertBuildStatus(Result.UNSTABLE, unstable);
        assertThat(descriptor.getChoiceList("envs"), not(hasItem("unstable-env")));

        // Success SHOULD add edited value
        WorkflowRun success = runPipelineWithValue(job, "echo 'success'", "ENV", "prod");
        j.assertBuildStatus(Result.SUCCESS, success);
        assertThat(descriptor.getChoiceList("envs"), contains("dev", "staging", "prod"));
    }

    @Test
    void testGlobalChoiceAddEditedValueOnPipelineCompletedAndUnstable(JenkinsRule j) throws Exception {
        GlobalTextareaChoiceListProvider.DescriptorImpl descriptor = getGlobalDescriptor();
        descriptor.setChoiceListEntryList(List.of(new GlobalTextareaChoiceListEntry("targets", "alpha", true)));
        descriptor.save();

        WorkflowJob job = j.createProject(WorkflowJob.class, "pipeline-global-completed");
        GlobalTextareaChoiceListProvider provider =
                new GlobalTextareaChoiceListProvider("targets", null, true, WhenToAdd.Completed);
        job.addProperty(new ParametersDefinitionProperty(
                new ExtensibleChoiceParameterDefinition("TARGET", provider, true, "")));

        WorkflowRun failed = runPipelineWithValue(job, "error 'fail'", "TARGET", "beta");
        j.assertBuildStatus(Result.FAILURE, failed);
        assertThat(descriptor.getChoiceList("targets"), contains("alpha", "beta"));
    }

    @Test
    void testGlobalChoiceAddEditedValueRespectsGlobalAndJobDisabledFlags(JenkinsRule j) throws Exception {
        GlobalTextareaChoiceListProvider.DescriptorImpl descriptor = getGlobalDescriptor();
        descriptor.setChoiceListEntryList(List.of(new GlobalTextareaChoiceListEntry("locked", "v1\nv2", false)));
        descriptor.save();

        WorkflowJob job = j.createProject(WorkflowJob.class, "pipeline-global-disabled");
        GlobalTextareaChoiceListProvider provider =
                new GlobalTextareaChoiceListProvider("locked", null, true, WhenToAdd.Triggered);
        job.addProperty(
                new ParametersDefinitionProperty(new ExtensibleChoiceParameterDefinition("VER", provider, true, "")));

        WorkflowRun run = runPipelineWithValue(job, "echo 'ok'", "VER", "v3");
        j.assertBuildStatus(Result.SUCCESS, run);
        assertThat(descriptor.getChoiceList("locked"), contains("v1", "v2"));
    }

    @Test
    void testTextareaChoiceAddEditedValueOnPipeline(JenkinsRule j) throws Exception {
        WorkflowJob job = j.createProject(WorkflowJob.class, "pipeline-textarea-edited");
        TextareaChoiceListProvider provider =
                new TextareaChoiceListProvider("one\ntwo", null, true, WhenToAdd.CompletedStable);
        job.addProperty(
                new ParametersDefinitionProperty(new ExtensibleChoiceParameterDefinition("ITEM", provider, true, "")));

        WorkflowRun run = runPipelineWithValue(job, "echo 'ok'", "ITEM", "three");
        j.assertBuildStatus(Result.SUCCESS, run);

        ParametersDefinitionProperty prop = job.getProperty(ParametersDefinitionProperty.class);
        ExtensibleChoiceParameterDefinition def =
                (ExtensibleChoiceParameterDefinition) prop.getParameterDefinition("ITEM");
        assertThat(def.getChoiceList(), contains("one", "two", "three"));
    }
}
