/*  Copyright (c) 2006-2025 the original author or authors.
    All rights reserved.

    Redistribution and use of this software in source and binary forms,
    with or without modification, are permitted provided that the following
    conditions are met:

    * Redistributions of source code must retain the above
      copyright notice, this list of conditions and the
      following disclaimer.

    * Redistributions in binary form must reproduce the above
      copyright notice, this list of conditions and the
      following disclaimer in the documentation and/or other
      materials provided with the distribution.

    * The name of Web-Harvest may not be used to endorse or promote
      products derived from this software without specific prior
      written permission.

    THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
    AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
    IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
    ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
    LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
    CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
    SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
    INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
    CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
    ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
    POSSIBILITY OF SUCH DAMAGE.

    You can contact Vladimir Nikic by sending e-mail to
    nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
    subject line.
*/
package org.webharvest.runtime.templaters;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.scripting.ScriptSource;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.CommonUtil;

import com.google.inject.Inject;

/**
 * Simple templater - replaces ${expression} sequences in string with evaluated expressions.
 * Specified script engine is used for evaluation.
 */
public class BaseTemplater {

    private static final Logger LOGGER = LoggerFactory.getLogger(BaseTemplater.class);

    /**
     * Legacy fallback for DynamicScopeContext implementations that do not expose
     * a runtime-owned ScriptEngineFactory. Internal ScraperContext instances use
     * their own injected factory and never select an engine through this field.
     *
     * @deprecated Prefer the ScriptEngineFactory bound to the supplied context.
     */
    @Deprecated
    @Inject
    public static ScriptEngineFactory scriptEngineFactory;

    /** Opening delimiter used to identify an expression in a template. */
    public static String VAR_START = "${";
    /** Closing delimiter used to identify the end of a template expression. */
    public static String VAR_END = "}";

    /**
     * Evaluates a template and converts its result to a string using the context charset.
     *
     * @param source template text containing zero or more {@code ${expression}} sequences
     * @param language scripting language to use, or {@code null} to use the context language
     * @param context runtime context used for expression evaluation and character conversion
     * @return the evaluated text, or {@code null} when the resulting variable is empty
     * @throws IllegalStateException if an expression requires evaluation but no script engine factory is available
     * @throws RuntimeException if expression evaluation fails
     */
    public static String evaluateToString(String source, ScriptingLanguage language, DynamicScopeContext context) {
        LOGGER.debug("evaluateToString: source length={}, language={}", source == null ? -1 : source.length(), language);
        LOGGER.trace("evaluateToString: evaluating template");
        final Variable result = evaluateToVariable(source, language, context);
        String resultStr = result.isEmpty() ? null : result.toString(context.getCharset());
        LOGGER.debug("evaluateToString: result length={}", resultStr == null ? -1 : resultStr.length());
        return resultStr;
    }

    /**
     * Evaluates a template and returns its result without forcing string conversion.
     *
     * <p>A {@code null} source produces {@link EmptyVariable#INSTANCE}. If no expression
     * delimiter is present, or no scripting language is configured, the source is
     * returned as a node variable without script evaluation.</p>
     *
     * @param source template text to evaluate, or {@code null}
     * @param language scripting language to use, or {@code null} to use the context language
     * @param context runtime context supplying language, engine factory and evaluation state
     * @return the evaluated value, or {@link EmptyVariable#INSTANCE} for a null source
     * @throws IllegalStateException if an expression requires evaluation but no script engine factory is available
     * @throws RuntimeException if expression evaluation fails
     */
    public static Variable evaluateToVariable(final String source,
            final ScriptingLanguage language,
            final DynamicScopeContext context) {
        if (source == null) {
            return EmptyVariable.INSTANCE;
        }
        final ScriptingLanguage scriptingLanguage =
            language != null ? language : context.getScriptingLanguage();

        return evaluateToVariableInternal(source, scriptingLanguage, context);
    }

    private static ScriptEngineFactory resolveScriptEngineFactory(final DynamicScopeContext context) {
        ScriptEngineFactory factory = context.getScriptEngineFactory();
        if (factory == null) {
            factory = scriptEngineFactory;
        }
        if (factory == null) {
            throw new IllegalStateException("No ScriptEngineFactory is available for this context");
        }
        return factory;
    }

    private static Variable evaluateToVariableInternal(final String source,
            final ScriptingLanguage language,
            final DynamicScopeContext context) {
          int startIndex = source.indexOf(VAR_START);

          if (startIndex < 0) {
              return new NodeVariable(source);
          }

          // If scripting language is null, return the source as-is (no evaluation)
          if (language == null) {
              return new NodeVariable(source);
          }

          final ScriptEngineFactory factory = resolveScriptEngineFactory(context);

          final List<Object> result = new ArrayList<Object>();
          int endIndex = -1;

          while (0 <= startIndex && startIndex < source.length()) {
              if (endIndex + 1 < startIndex) {
                  result.add(source.substring(endIndex + 1, startIndex));
              }
              endIndex = source.indexOf(VAR_END, startIndex);

              if (endIndex > startIndex) {
                  final ScriptSource scriptSource = new ScriptSource(
                          source.substring(startIndex + VAR_START.length(),
                                  endIndex), language);
                  final Object resultObj = factory.
                          getEngine(scriptSource).
                          evaluate(context, scriptSource);

                  if (resultObj != null) {
                      result.add(resultObj);
                  }
              }

              startIndex = source.indexOf(VAR_START, Math.max(endIndex + VAR_END.length(), startIndex + 1));
          }

          if (endIndex + 1 < source.length()) {
              result.add(source.substring(endIndex + 1));
          }

          return CommonUtil.createVariable(result.size() == 1 ? result.get(0) : StringUtils.join(result, null));
    }
}