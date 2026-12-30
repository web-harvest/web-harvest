package org.webharvest.semantic;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

/**
 * Compares catalog-based and generation-bound structural validation on representative fixtures.
 *
 * <p>Generation-bound indexes intentionally use {@link PluginMetadataCatalog} metadata for
 * built-in elements present in the dispatch generation plus the {@code config} root; external
 * snapshot-only providers retain thinner projected metadata until enriched elsewhere.</p>
 */
public class GenerationBoundValidationCatalogParityTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    @DataProvider(name = "validBuiltinFixtures")
    public Object[][] validBuiltinFixtures() {
        return new Object[][] {
            {minimalConfigXml()},
            {defConfigXml("parity-a")},
            {setVarAliasConfigXml()},
        };
    }

    @Test(dataProvider = "validBuiltinFixtures")
    public void generationBoundValidationMatchesCatalogSuccess(String xml) {
        RuntimePluginRegistryGeneration generation =
                RuntimePluginRegistryGeneration.bootstrapBuiltIn("parity-runtime");
        PluginDescriptorIndex catalogIndex = PluginDescriptorIndex.fromCatalog();
        PluginDescriptorIndex generationIndex =
                PluginDescriptorIndex.fromRuntimeRegistryGeneration(generation);

        SemanticModel catalogModel = new SemanticModel(catalogIndex);
        SemanticModel generationModel = new SemanticModel(generationIndex);

        SemanticLoadResult catalogLoad = catalogModel.load(xml, SourceOrigin.unknown());
        SemanticLoadResult generationLoad = generationModel.load(xml, SourceOrigin.unknown());
        assertTrue(catalogLoad.isSuccessful(), catalogLoad.getDiagnostics().toString());
        assertTrue(generationLoad.isSuccessful(), generationLoad.getDiagnostics().toString());

        StructuralValidationResult catalogValidation = catalogModel.validateStructural(
                catalogLoad.getDocument().orElseThrow());
        StructuralValidationResult generationValidation = generationModel.validateStructural(
                generationLoad.getDocument().orElseThrow());

        assertEquals(
                catalogValidation.isSuccessful(),
                generationValidation.isSuccessful(),
                "catalog=" + catalogValidation.getDiagnostics()
                        + " generation=" + generationValidation.getDiagnostics());
        assertTrue(generationValidation.isSuccessful(), generationValidation.getDiagnostics().toString());
    }

    private static String minimalConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\"/>";
    }

    private static String defConfigXml(String value) {
        return "<config xmlns=\"" + CORE_NS + "\">"
                + "<def var=\"result\" value=\"" + value + "\"/>"
                + "</config>";
    }

    private static String setVarAliasConfigXml() {
        return "<config xmlns=\"" + CORE_NS + "\">"
                + "<set-var name=\"x\"><template>1</template></set-var>"
                + "</config>";
    }
}