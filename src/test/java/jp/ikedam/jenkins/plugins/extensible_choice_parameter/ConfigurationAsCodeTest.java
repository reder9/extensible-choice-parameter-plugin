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

import static io.jenkins.plugins.casc.misc.Util.getUnclassifiedRoot;
import static io.jenkins.plugins.casc.misc.Util.toYamlString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jenkins.plugins.casc.ConfigurationAsCode;
import io.jenkins.plugins.casc.ConfigurationContext;
import io.jenkins.plugins.casc.ConfiguratorRegistry;
import io.jenkins.plugins.casc.misc.ConfiguredWithCode;
import io.jenkins.plugins.casc.misc.JenkinsConfiguredWithCodeRule;
import io.jenkins.plugins.casc.misc.junit.jupiter.WithJenkinsConfiguredWithCode;
import io.jenkins.plugins.casc.model.CNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import jenkins.model.Jenkins;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@WithJenkinsConfiguredWithCode
class ConfigurationAsCodeTest {

    @Test
    @ConfiguredWithCode("configuration-as-code.yml")
    void shouldSupportConfigurationAsCode(JenkinsConfiguredWithCodeRule j) throws Exception {
        ExtensibleChoiceParameterDefinition.DescriptorImpl paramDescriptor =
                Jenkins.get().getDescriptorByType(ExtensibleChoiceParameterDefinition.DescriptorImpl.class);
        GlobalTextareaChoiceListProvider.DescriptorImpl globalProviderDescriptor =
                Jenkins.get().getDescriptorByType(GlobalTextareaChoiceListProvider.DescriptorImpl.class);

        // Verify provider enablement loaded from JCasC
        assertTrue(paramDescriptor.isProviderEnabled(globalProviderDescriptor));
        assertTrue(paramDescriptor.isProviderEnabled(
                Jenkins.get().getDescriptorByType(TextareaChoiceListProvider.DescriptorImpl.class)));
        assertTrue(paramDescriptor.isProviderEnabled(
                Jenkins.get().getDescriptorByType(FilenameChoiceListProvider.DescriptorImpl.class)));
        assertFalse(paramDescriptor.isProviderEnabled(
                Jenkins.get().getDescriptorByType(SystemGroovyChoiceListProvider.DescriptorImpl.class)));

        // Verify global choice list entries loaded and accessible via provider
        List<GlobalTextareaChoiceListEntry> entries = globalProviderDescriptor.getChoiceListEntryList();
        assertThat(entries, hasSize(2));

        GlobalTextareaChoiceListEntry envEntry = globalProviderDescriptor.getChoiceListEntry("environments");
        assertThat(envEntry, is(notNullValue()));
        assertThat(envEntry.getChoiceList(), contains("dev", "staging", "prod"));
        assertFalse(envEntry.isAllowAddEditedValue());

        GlobalTextareaChoiceListEntry regionEntry = globalProviderDescriptor.getChoiceListEntry("regions");
        assertThat(regionEntry, is(notNullValue()));
        assertThat(regionEntry.getChoiceList(), contains("us-east-1", "us-west-2"));
        assertTrue(regionEntry.isAllowAddEditedValue());

        // Verify GlobalTextareaChoiceListProvider resolves JCasC-configured choices directly
        GlobalTextareaChoiceListProvider provider =
                new GlobalTextareaChoiceListProvider("environments", "staging", false, null);
        assertThat(provider.getChoiceList(), contains("dev", "staging", "prod"));

        // Verify persistence to disk by reloading descriptors from XML
        ExtensibleChoiceParameterDefinition.DescriptorImpl reloadedParamDescriptor =
                new ExtensibleChoiceParameterDefinition.DescriptorImpl();
        assertFalse(reloadedParamDescriptor.isProviderEnabled(
                Jenkins.get().getDescriptorByType(SystemGroovyChoiceListProvider.DescriptorImpl.class)));

        GlobalTextareaChoiceListProvider.DescriptorImpl reloadedGlobalDescriptor =
                new GlobalTextareaChoiceListProvider.DescriptorImpl();
        assertThat(reloadedGlobalDescriptor.getChoiceListEntryList(), hasSize(2));
        assertThat(reloadedGlobalDescriptor.getChoiceList("regions"), contains("us-east-1", "us-west-2"));
    }

    @Test
    @ConfiguredWithCode("configuration-as-code.yml")
    void shouldExportAndRoundTripConfigurationAsCode(JenkinsConfiguredWithCodeRule j, @TempDir Path tempDir)
            throws Exception {
        ConfiguratorRegistry registry = ConfiguratorRegistry.get();
        ConfigurationContext context = new ConfigurationContext(registry);
        CNode yourAttribute = getUnclassifiedRoot(context).get("extensibleChoiceParameter");

        assertThat(yourAttribute, is(notNullValue()));
        String exportedSection = toYamlString(yourAttribute);

        assertThat(exportedSection, containsString("globalChoiceListEntries:"));
        assertThat(exportedSection, containsString("name: \"environments\""));
        assertThat(exportedSection, containsString("name: \"regions\""));
        assertThat(exportedSection, containsString("allowAddEditedValue: true"));
        assertThat(exportedSection, containsString("disabledChoiceListProviders:"));
        assertThat(
                exportedSection,
                containsString("jp.ikedam.jenkins.plugins.extensible_choice_parameter.SystemGroovyChoiceListProvider"));

        // Clear live configuration and re-apply the exported YAML to prove lossless round-trip
        ExtensibleChoiceParameterDefinition.DescriptorImpl paramDescriptor =
                Jenkins.get().getDescriptorByType(ExtensibleChoiceParameterDefinition.DescriptorImpl.class);
        GlobalTextareaChoiceListProvider.DescriptorImpl globalProviderDescriptor =
                Jenkins.get().getDescriptorByType(GlobalTextareaChoiceListProvider.DescriptorImpl.class);
        paramDescriptor.setGlobalChoiceListEntries(Collections.emptyList());
        paramDescriptor.setDisabledChoiceListProviders(Collections.emptyList());

        assertThat(globalProviderDescriptor.getChoiceListEntryList(), is(empty()));
        assertTrue(paramDescriptor.isProviderEnabled(
                Jenkins.get().getDescriptorByType(SystemGroovyChoiceListProvider.DescriptorImpl.class)));

        StringBuilder fullYaml = new StringBuilder("unclassified:\n  extensibleChoiceParameter:\n");
        for (String line : exportedSection.split("\\r?\\n")) {
            fullYaml.append("    ").append(line).append('\n');
        }
        Path exportedFile = tempDir.resolve("exported-jcasc.yml");
        Files.writeString(exportedFile, fullYaml.toString(), StandardCharsets.UTF_8);

        ConfigurationAsCode.get().configure(exportedFile.toUri().toString());

        assertFalse(paramDescriptor.isProviderEnabled(
                Jenkins.get().getDescriptorByType(SystemGroovyChoiceListProvider.DescriptorImpl.class)));
        assertThat(globalProviderDescriptor.getChoiceList("environments"), contains("dev", "staging", "prod"));
        assertThat(globalProviderDescriptor.getChoiceList("regions"), contains("us-east-1", "us-west-2"));
        assertTrue(globalProviderDescriptor.getChoiceListEntry("regions").isAllowAddEditedValue());
        assertFalse(globalProviderDescriptor.getChoiceListEntry("environments").isAllowAddEditedValue());
    }
}
