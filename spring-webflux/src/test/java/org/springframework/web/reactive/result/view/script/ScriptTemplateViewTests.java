/*
 * Copyright 2002-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.springframework.web.reactive.result.view.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.script.Invocable;
import javax.script.ScriptEngine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.DirectFieldAccessor;
import org.springframework.context.ApplicationContextException;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.testfixture.http.server.reactive.MockServerHttpRequest;
import org.springframework.web.testfixture.server.MockServerWebExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.InstanceOfAssertFactories.BOOLEAN;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link ScriptTemplateView}.
 */
public class ScriptTemplateViewTests {

	private static final String CLASSPATH_SCRIPT_LOCATION =
			"classpath:org/springframework/web/reactive/result/view/script/";

	private static final String OUTSIDE_LOCATION =
			"classpath:org/springframework/web/reactive/result/view/freemarker/test.ftl";

	private ScriptTemplateView view;

	private ScriptTemplateConfigurer configurer;

	private StaticApplicationContext context;


	@BeforeEach
	public void setup() {
		this.configurer = new ScriptTemplateConfigurer();
		this.context = new StaticApplicationContext();
		this.context.getBeanFactory().registerSingleton("scriptTemplateConfigurer", this.configurer);
		this.view = new ScriptTemplateView();
	}


	@Test
	public void missingTemplate() throws Exception {
		this.context.refresh();
		this.view.setResourceLoaderPath("classpath:org/springframework/web/reactive/result/view/script/");
		this.view.setUrl("missing.txt");
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.configurer.setRenderFunction("render");
		this.view.setApplicationContext(this.context);
		assertThat(this.view.checkResourceExists(Locale.ENGLISH)).isFalse();
	}

	@Test
	public void missingScriptTemplateConfig() throws Exception {
		assertThatExceptionOfType(ApplicationContextException.class).isThrownBy(() ->
						this.view.setApplicationContext(new StaticApplicationContext()))
				.withMessageContaining("ScriptTemplateConfig");
	}

	@Test
	public void detectScriptTemplateConfigWithEngine() {
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		this.configurer.setEngine(engine);
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");
		this.configurer.setCharset(StandardCharsets.ISO_8859_1);
		this.configurer.setSharedEngine(true);

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.context);
		assertThat(accessor.getPropertyValue("engine")).isEqualTo(engine);
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("defaultCharset")).isEqualTo(StandardCharsets.ISO_8859_1);
		assertThat(accessor.getPropertyValue("sharedEngine")).asInstanceOf(BOOLEAN).isTrue();
	}

	@Test
	public void detectScriptTemplateConfigWithEngineName() {
		this.configurer.setEngineName("jython");
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.context);
		assertThat(accessor.getPropertyValue("engineName")).isEqualTo("jython");
		assertThat(accessor.getPropertyValue("engine")).isNotNull();
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("defaultCharset")).isEqualTo(StandardCharsets.UTF_8);
	}

	@Test
	public void customEngineAndRenderFunction() throws Exception {
		ScriptEngine engine = mock(InvocableScriptEngine.class);
		given(engine.get("key")).willReturn("value");
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setApplicationContext(this.context);
		engine = this.view.getEngine();
		assertThat(engine).isNotNull();
		assertThat(engine.get("key")).isEqualTo("value");
		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		assertThat(accessor.getPropertyValue("renderObject")).isNull();
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("defaultCharset")).isEqualTo(StandardCharsets.UTF_8);
	}

	@Test
	public void nonSharedEngine() throws Exception {
		int iterations = 20;
		this.view.setEngineName("jython");
		this.view.setRenderFunction("render");
		this.view.setSharedEngine(false);
		this.view.setApplicationContext(this.context);
		ExecutorService executor = Executors.newFixedThreadPool(4);
		List<Future<Boolean>> results = new ArrayList<>();
		for (int i = 0; i < iterations; i++) {
			results.add(executor.submit(() -> view.getEngine() != null));
		}
		assertThat(results.size()).isEqualTo(iterations);
		for (int i = 0; i < iterations; i++) {
			assertThat((boolean) results.get(i).get()).isTrue();
		}
		executor.shutdown();
	}

	@Test
	public void nonInvocableScriptEngine() throws Exception {
		this.view.setEngine(mock(ScriptEngine.class));
		this.view.setApplicationContext(this.context);
	}

	@Test
	public void nonInvocableScriptEngineWithRenderFunction() throws Exception {
		this.view.setEngine(mock(ScriptEngine.class));
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
				this.view.setApplicationContext(this.context));
	}

	@Test
	public void engineAndEngineNameBothDefined() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setEngineName("test");
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.context))
				.withMessageContaining("You should define either 'engine', 'engineSupplier', or 'engineName'.");
	}

	@Test  // gh-23258
	public void engineAndEngineSupplierBothDefined() {
		ScriptEngine engine = mock(InvocableScriptEngine.class);
		this.view.setEngineSupplier(() -> engine);
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.context))
				.withMessageContaining("You should define either 'engine', 'engineSupplier', or 'engineName'.");
	}

	@Test  // gh-23258
	public void engineNameAndEngineSupplierBothDefined() {
		this.view.setEngineSupplier(() -> mock(InvocableScriptEngine.class));
		this.view.setEngineName("test");
		this.view.setRenderFunction("render");
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.context))
				.withMessageContaining("You should define either 'engine', 'engineSupplier', or 'engineName'.");
	}

	@Test
	public void engineSetterAndNonSharedEngine() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setSharedEngine(false);
		assertThatIllegalArgumentException().isThrownBy(() ->
						this.view.setApplicationContext(this.context))
				.withMessageContaining("sharedEngine");
	}

	@Test
	public void resourceLoaderPath() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setApplicationContext(this.context);
		DirectFieldAccessor viewAccessor = new DirectFieldAccessor(this.view);
		String[] resourceLoaderPaths = (String[]) viewAccessor.getPropertyValue("resourceLoaderPaths");
		assertThat(resourceLoaderPaths).containsExactly("classpath:");

		this.view.setResourceLoaderPath("classpath:org/springframework/web/reactive/result/view/script/");
		resourceLoaderPaths = (String[]) viewAccessor.getPropertyValue("resourceLoaderPaths");
		assertThat(resourceLoaderPaths).containsExactly("classpath:org/springframework/web/reactive/result/view/script/");

		this.view.setResourceLoaderPath("classpath:org/springframework/web/reactive/result/view/script");
		resourceLoaderPaths = (String[]) viewAccessor.getPropertyValue("resourceLoaderPaths");
		assertThat(resourceLoaderPaths).containsExactly("classpath:org/springframework/web/reactive/result/view/script/");
	}

	@Test  // gh-35933
	public void getResourceIsRestrictedToResourceLoaderPath() throws Exception {
		this.context.refresh();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.configurer.setRenderFunction("render");
		this.view.setResourceLoaderPath("classpath:org/springframework/web/reactive/result/view/script/");
		this.view.setApplicationContext(this.context);

		// A template that really is under the configured location still resolves.
		assertThat(this.view.getResource("empty.txt")).isNotNull();

		// "log4j2-test.xml" sits at the classpath root, i.e. outside the configured location.
		for (String location : escapeLocations("log4j2-test.xml")) {
			assertThat(this.view.getResource(location)).as(location).isNull();
		}
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsRelativeTraversal() {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);

		// Sanity check: the traversal target does exist, outside the configured location.
		assertThat(this.context.getResource(OUTSIDE_LOCATION).exists()).isTrue();
		// A template inside the configured location is still resolved.
		assertThat(this.view.getResource("empty.txt")).isNotNull();

		assertThat(this.view.getResource("../freemarker/test.ftl")).isNull();
		assertThat(this.view.getResource("jython/../../freemarker/test.ftl")).isNull();
		assertThat(this.view.getResource("/../freemarker/test.ftl")).isNull();
		assertThat(this.view.getResource("  /  /../freemarker/test.ftl")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsBackslashTraversal() {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);

		assertThat(this.view.getResource("..\\freemarker\\test.ftl")).isNull();
		assertThat(this.view.getResource("jython\\..\\..\\freemarker\\test.ftl")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsRelativeTraversalWithFileLocation() {
		initViewWithResourceLoaderPath(scriptDirectoryUrl());

		// A template inside the configured location is still resolved.
		assertThat(this.view.getResource("empty.txt")).isNotNull();

		assertThat(this.view.getResource("../freemarker/test.ftl")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsEncodedTraversalWithFileLocation() {
		initViewWithResourceLoaderPath(scriptDirectoryUrl());

		assertThat(this.view.getResource("%2e%2e/freemarker/test.ftl")).isNull();
		assertThat(this.view.getResource("%2e%2e%2ffreemarker%2ftest.ftl")).isNull();
		assertThat(this.view.getResource("%252e%252e/freemarker/test.ftl")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsUrlAndPrefixedLocations() throws Exception {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);

		assertThat(this.view.getResource(OUTSIDE_LOCATION)).isNull();
		assertThat(this.view.getResource("classpath:/org/springframework/web/reactive/result/view/freemarker/test.ftl")).isNull();
		assertThat(this.view.getResource(this.context.getResource(OUTSIDE_LOCATION).getURL().toString())).isNull();
		assertThat(this.view.getResource("/" + this.context.getResource(OUTSIDE_LOCATION).getURL())).isNull();
		assertThat(this.view.getResource("file:/etc/passwd")).isNull();
		assertThat(this.view.getResource("url:file:/etc/passwd")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsEmptyLocations() {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);

		assertThat(this.view.getResource("")).isNull();
		assertThat(this.view.getResource("   ")).isNull();
		assertThat(this.view.getResource("%")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsMetaInfLocations() {
		initViewWithResourceLoaderPath("classpath:");

		// Sanity check: the protected resource does exist under the configured location.
		assertThat(this.context.getResource("classpath:META-INF/MANIFEST.MF").exists()).isTrue();

		assertThat(this.view.getResource("META-INF/MANIFEST.MF")).isNull();
		assertThat(this.view.getResource("/META-INF/MANIFEST.MF")).isNull();
		assertThat(this.view.getResource("%4dETA-INF/MANIFEST.MF")).isNull();
		assertThat(this.view.getResource("../../../../../META-INF/MANIFEST.MF")).isNull();
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsWebInfAndMetaInfLocationsWithFileLocation(@TempDir Path root) throws Exception {
		Files.createDirectories(root.resolve("templates"));
		Files.writeString(root.resolve("templates/page.html"), "page");
		Files.createDirectories(root.resolve("WEB-INF"));
		Files.writeString(root.resolve("WEB-INF/web.xml"), "secret");
		Files.createDirectories(root.resolve("META-INF"));
		Files.writeString(root.resolve("META-INF/secret.txt"), "secret");
		initViewWithResourceLoaderPath(root.toUri().toURL().toExternalForm());

		// A template under the configured location is still resolved.
		assertThat(this.view.getResource("templates/page.html")).isNotNull();

		assertThat(this.view.getResource("WEB-INF/web.xml")).isNull();
		assertThat(this.view.getResource("/WEB-INF/web.xml")).isNull();
		assertThat(this.view.getResource("templates/../WEB-INF/web.xml")).isNull();
		assertThat(this.view.getResource("WEB-INF%2fweb.xml")).isNull();
		assertThat(this.view.getResource("META-INF/secret.txt")).isNull();
	}

	@Test  // CVE-2026-22737
	public void checkResourceExistsRejectsTraversalTemplateUrl() throws Exception {
		initViewWithResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);

		this.view.setUrl("../freemarker/test.ftl");
		assertThat(this.view.checkResourceExists(Locale.ENGLISH)).isFalse();
		assertThatIllegalStateException()
				.isThrownBy(() -> this.view.getTemplate("../freemarker/test.ftl"))
				.withMessageContaining("not found");

		MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/"));
		assertThatIllegalStateException()
				.isThrownBy(() -> this.view.renderInternal(new HashMap<>(), MediaType.TEXT_HTML, exchange).block())
				.withStackTraceContaining("not found");
	}

	@Test  // CVE-2026-22737
	public void renderingContextTemplateLoaderRejectsTraversal() throws Exception {
		this.context.refresh();
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		given(engine.invokeFunction(any(), any(), any(), any())).willAnswer(invocation -> {
			RenderingContext renderingContext = invocation.getArgument(3);
			Map<String, Object> model = invocation.getArgument(2);
			return "[" + renderingContext.getTemplateLoader().apply((String) model.get("include")) + "]";
		});
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);
		this.view.setUrl("empty.txt");
		this.view.setApplicationContext(this.context);

		// A template under the configured location can still be included.
		Map<String, Object> model = new HashMap<>();
		model.put("include", "empty.txt");
		MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/"));
		this.view.renderInternal(model, MediaType.TEXT_HTML, exchange).block();
		assertThat(exchange.getResponse().getBodyAsString().block()).isEqualTo("[]");

		for (String include : List.of("../freemarker/test.ftl", "..%2ffreemarker%2ftest.ftl", OUTSIDE_LOCATION)) {
			Map<String, Object> traversalModel = new HashMap<>();
			traversalModel.put("include", include);
			MockServerWebExchange traversalExchange = MockServerWebExchange.from(MockServerHttpRequest.get("/"));
			assertThatIllegalStateException()
					.isThrownBy(() -> this.view.renderInternal(traversalModel, MediaType.TEXT_HTML, traversalExchange).block())
					.withStackTraceContaining("not found");
		}
	}

	@Test  // CVE-2026-22737
	public void loadScriptsRejectsTraversal() {
		this.context.refresh();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(CLASSPATH_SCRIPT_LOCATION);
		this.view.setScripts("../freemarker/test.ftl");
		assertThatIllegalStateException()
				.isThrownBy(() -> this.view.setApplicationContext(this.context))
				.withMessageContaining("not found");
	}

	@Test  // gh-23258
	public void engineSupplierWithSharedEngine() {
		this.configurer.setEngineSupplier(() -> mock(InvocableScriptEngine.class));
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");
		this.configurer.setSharedEngine(true);

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.context);
		ScriptEngine engine1 = this.view.getEngine();
		ScriptEngine engine2 = this.view.getEngine();
		assertThat(engine1).isNotNull();
		assertThat(engine2).isNotNull();
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("sharedEngine")).asInstanceOf(BOOLEAN).isTrue();
	}

	@SuppressWarnings("unchecked")
	@Test  // gh-23258
	public void engineSupplierWithNonSharedEngine() {
		this.configurer.setEngineSupplier(() -> mock(InvocableScriptEngine.class));
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");
		this.configurer.setSharedEngine(false);

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.context);
		ScriptEngine engine1 = this.view.getEngine();
		ScriptEngine engine2 = this.view.getEngine();
		assertThat(engine1).isNotNull();
		assertThat(engine2).isNotNull();
		assertThat(accessor.getPropertyValue("renderObject")).isEqualTo("Template");
		assertThat(accessor.getPropertyValue("renderFunction")).isEqualTo("render");
		assertThat(accessor.getPropertyValue("sharedEngine")).asInstanceOf(BOOLEAN).isFalse();
	}

	/**
	 * Directory traversal vectors trying to reach {@code target}, which is expected
	 * to live outside the configured {@code resourceLoaderPath}.
	 */
	private static List<String> escapeLocations(String target) throws IOException {
		List<String> locations = new ArrayList<>();
		locations.add("/" + target);
		locations.add(target);
		locations.add("../" + target);
		locations.add("../../../../../../" + target);
		locations.add("..\\..\\..\\..\\..\\..\\" + target);
		locations.add("..%2f..%2f..%2f..%2f..%2f..%2f" + target);
		locations.add("%252e%252e%252f%252e%252e%252f%252e%252e%252f%252e%252e%252f" + target);
		locations.add("classpath:/" + target);
		locations.add(new ClassPathResource(target).getURL().toString());
		return locations;
	}

	private void initViewWithResourceLoaderPath(String resourceLoaderPath) {
		this.context.refresh();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(resourceLoaderPath);
		this.view.setApplicationContext(this.context);
	}

	private String scriptDirectoryUrl() {
		// Derived from a known resource so that the "file:" URL points at the test resources
		// output directory rather than at the (same-named) test classes directory.
		String url = getClass().getResource("/org/springframework/web/reactive/result/view/script/empty.txt").toString();
		return url.substring(0, url.lastIndexOf('/') + 1);
	}

	private interface InvocableScriptEngine extends ScriptEngine, Invocable {
	}

}
