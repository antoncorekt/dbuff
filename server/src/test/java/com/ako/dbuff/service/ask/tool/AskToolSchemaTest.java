package com.ako.dbuff.service.ask.tool;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import static org.assertj.core.api.Assertions.assertThat;

class AskToolSchemaTest {

  private static final Set<String> STRICT_FORBIDDEN =
      Set.of(
          "minimum",
          "maximum",
          "exclusiveMinimum",
          "exclusiveMaximum",
          "multipleOf",
          "minLength",
          "maxLength",
          "pattern",
          "format",
          "minItems",
          "maxItems",
          "uniqueItems",
          "oneOf",
          "allOf",
          "not");

  @Test
  void noToolSchemaUsesKeywordsStrictModeRejects() throws Exception {
    List<AskTool> tools = allTools();
    assertThat(tools).hasSizeGreaterThanOrEqualTo(10);

    List<String> violations = new ArrayList<>();
    for (AskTool tool : tools) {
      collect(tool.name(), tool.inputSchema(), violations);
    }

    assertThat(violations).isEmpty();
  }

  private static void collect(String path, Object node, List<String> violations) {
    if (node instanceof Map<?, ?> map) {
      map.forEach(
          (key, value) -> {
            String child = path + "." + key;
            if (STRICT_FORBIDDEN.contains(String.valueOf(key)) && !isPropertyName(path)) {
              violations.add(child);
            }
            collect(child, value, violations);
          });
    } else if (node instanceof Iterable<?> items) {
      int i = 0;
      for (Object item : items) {
        collect(path + "[" + i++ + "]", item, violations);
      }
    }
  }

  private static boolean isPropertyName(String path) {
    return path.endsWith(".properties");
  }

  private static List<AskTool> allTools() throws Exception {
    ClassPathScanningCandidateComponentProvider scanner =
        new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AssignableTypeFilter(AskTool.class));
    List<AskTool> tools = new ArrayList<>();
    for (BeanDefinition def : scanner.findCandidateComponents("com.ako.dbuff.service.ask")) {
      Class<?> type = Class.forName(def.getBeanClassName());
      Constructor<?> ctor = type.getDeclaredConstructors()[0];
      ctor.setAccessible(true);
      Object[] params =
          java.util.Arrays.stream(ctor.getParameterTypes())
              .map(t -> t.isPrimitive() || t == String.class ? null : Mockito.mock(t))
              .toArray();
      tools.add((AskTool) ctor.newInstance(params));
    }
    return tools;
  }
}
