/*
 * Copyright 2014-2026 Netflix, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.netflix.spectator.impl.matcher;

import com.netflix.spectator.impl.PatternExpr;
import com.netflix.spectator.impl.PatternMatcher;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class LeadingLookaheadPatternMatcherTest extends AbstractPatternMatcherTest {

  @Override
  protected void testRE(String regex, String value) {
    PatternExpr expr = PatternMatcher.compile(regex).toPatternExpr(1000);
    if (expr != null) {
      check(Pattern.compile("^.*(" + regex + ")", Pattern.DOTALL), expr, re2Predicate(expr), value);
    }
  }

  private PatternExpr compileAtlas(String source) {
    return PatternMatcher.compile("^" + source).toPatternExpr(1000);
  }

  @Test
  public void positive() {
    PatternExpr expr = compileAtlas("(?=abc)ab");
    Assertions.assertNotNull(expr);
    Assertions.assertEquals("('^abc' AND '^ab')", expr.toString());
    Assertions.assertTrue(expr.matches("abcd"));
    Assertions.assertFalse(expr.matches("zabc"));
    Assertions.assertFalse(expr.matches("abd"));
  }

  @Test
  public void negative() {
    PatternExpr expr = compileAtlas("(?!abc)ab");
    Assertions.assertNotNull(expr);
    Assertions.assertEquals("(NOT '^abc' AND '^ab')", expr.toString());
    Assertions.assertTrue(expr.matches("abd"));
    Assertions.assertFalse(expr.matches("abcd"));
    Assertions.assertFalse(expr.matches("zab"));
  }

  @Test
  public void severalAndOptionalAnchor() {
    String regex = "(?=a)(?!ab)(?=a[bc])a.*";
    PatternExpr expr = compileAtlas(regex);
    Assertions.assertNotNull(expr);
    Assertions.assertEquals(expr, compileAtlas("^" + regex));
    Assertions.assertTrue(expr.matches("ac"));
    Assertions.assertFalse(expr.matches("ab"));
    Assertions.assertFalse(expr.matches("zac"));
  }

  @Test
  public void emptyRemainderAndAssertions() {
    Assertions.assertTrue(compileAtlas("(?=abc)").matches("abcd"));
    Assertions.assertFalse(compileAtlas("(?=abc)").matches("zabc"));
    Assertions.assertFalse(compileAtlas("(?!abc)").matches("abcd"));
    Assertions.assertTrue(compileAtlas("(?!abc)").matches("zabc"));
    Assertions.assertTrue(compileAtlas("(?=)").matches(""));
    Assertions.assertFalse(compileAtlas("(?!)").matches(""));
  }

  @Test
  public void anchoredRatherThanFind() {
    String source = "(?!a)b";
    Assertions.assertTrue(PatternMatcher.compile(source).matches("ab"));
    Assertions.assertNull(PatternMatcher.compile(source).toPatternExpr(32));
    PatternExpr expr = compileAtlas(source);
    Assertions.assertNotNull(expr);
    Assertions.assertFalse(expr.matches("ab"));
    Assertions.assertFalse(re2Predicate(expr).test("ab"));
  }

  @Test
  public void dotMatchesLineTerminators() {
    for (String source : Arrays.asList("(?=.*a).*a", "(?!.*b).*a", "(?=.)..")) {
      PatternExpr expr = compileAtlas(source);
      Assertions.assertNotNull(expr, source);
      Predicate<String> re2 = re2Predicate(expr);
      Pattern oracle = Pattern.compile("^" + source, Pattern.DOTALL);
      for (String value : Arrays.asList("\n", "a\n", "\na", "a\r\na", "b\na", "\u2028a")) {
        check(oracle, expr, re2, value);
      }
    }
  }

  @Test
  public void strictEndAnchor() {
    String source = "(?=a$)a$";
    PatternExpr expr = compileAtlas(source);
    Assertions.assertNotNull(expr);
    Assertions.assertTrue(Pattern.compile("^" + source, Pattern.DOTALL).matcher("a\n").find());
    Assertions.assertFalse(expr.matches("a\n"));
    Assertions.assertFalse(re2Predicate(expr).test("a\n"));
  }

  @Test
  public void declines() {
    List<String> patterns = Arrays.asList(
        "a(?=b)", "a(?!b)",
        "(?=a)a|b", "^(?!b)a|b", "(?=a)a|", "(?=a)a|(?=b)b",
        "(?=a)\\Q(a|b)\\E", "(?=\\Qa\\E)a",
        "(?=(?!b)a)a", "(?!(?=b)a)a", "(?=(?=a))a",
        "(?=a)a(?=b)", "(?=a)a(?!b)", "(?=a)a*(?!b)", "(?=a)(a(?!b))?",
        "(?=a)((?!b))a", "(?=a)(?:a|b(?=c))", "(?=a)(?!b)*a",
        "((?=a))a",
        "(?=a)?b", "(?!x)*y", "(?=a)+a", "(?=a){2}b", "(?=a)(?!b)?a",
        "^?(?=a)a", "^*(?!a)b", "^{0,1}(?=a)a", "^+(?=a)a"
    );
    for (String pattern : patterns) {
      Assertions.assertNull(compileAtlas(pattern), pattern);
    }
  }

  @Test
  public void unsupportedAndMalformedPatterns() {
    List<String> patterns = Arrays.asList(
        "(?<=a)b", "(?<!a)b", "(?=a)(?<=b)a", "(?=a)(?<!b)a",
        "(?=c)(?<=a>b)c", "(?=c)(?<!a>b)c", "(?=(?<=a>b)c)c",
        "(?=(?<=a)b)b", "(?i)(?=a)a", "(?=a)\\1", "(?=a)[\\Qa\\E]",
        "(?=a)(?i)b", "(?=a)\\cA", "(?=a)\\p{Missing}",
        "(?=foo)\\bfoo", "(?=a)\\Aa", "(?=a)a\\z", "(?=a)\\Ba",
        "(?=a)a\\Z", "(?=a)\\Ga", "(?=a)\\R", "(?=a)\\X", "(?=a)[\\b]",
        "(?=a)(?<",
        "(?=a", "(?=a))", "(?=a)(b", "(?=a)[", "(?=a)\\", "(?=a\\)"
    );
    for (String pattern : patterns) {
      Assertions.assertThrows(IllegalArgumentException.class,
          () -> PatternMatcher.compile("^" + pattern), pattern);
    }
  }

  @Test
  public void generatedCorpus() {
    List<String> patterns = Arrays.asList(
        "(?!.*(baseline|canary)).*$", "(?=.*(baseline|canary)).*$",
        "(?=a)(?!b)a", "(?!ab)(?!ac)(?=a)a.*$",
        "(?=a(b|c(a|b)))a.*", "(?=(?:ab|ac))(?:a|b)+$",
        "(?=[()])[()]", "(?![()])a.*", "(?=[()|])[()|]$",
        "(?=[()?!<=>])[()?!<=>]+$", "(?=[[()]a])[()a]",
        "(?=\\(a\\))\\(a\\)$", "(?!\\(b\\))\\([ab]\\)",
        "(?=a\\|b)a\\|b$", "(?=a)[a|b]+$", "(?=a)(?:a|b)$",
        "(?=a)(?<name>ab|ac)", "(?=a)[ab]{1,3}$", "(?=a)a?b*$",
        "(?=a)a.*b", "(?!ab)ab*", "(?=a$)a$", "(?!a$)a",
        "(?=a)", "(?!a)", "(?=)", "(?!)", "(?=)(?!b)a*",
        "(?=\\x2e)\\x2e", "(?=\\u0028a\\u0029)\\(a\\)", "(?=\\056)\\056",
        "(?=\\\\u0041)\\\\u0041", "(?=\\\\\\u0041)\\\\\\u0041",
        "(?=\\\\\\\\u0041)\\\\\\\\u0041", "(?=é)é", "(?=你好)你好",
        "(?=\\x5c)\\x5c", "(?=[a\\x2dc])[a\\x2dc]$", "(?=\\x7c)\\x7c",
        "(?=\\\\b)\\\\b"
    );
    List<String> values = new ArrayList<>();
    generate(values, "", "abc()|.", 4);
    values.addAll(Arrays.asList("\\u0041", "\\A", "\\\\u0041", "é", "你好", "\\", "-", "&", "\\b"));
    for (String prefix : Arrays.asList("", "a", "b", "baseline", "canary")) {
      for (String suffix : Arrays.asList("", "a", "b", "baseline", "canary")) {
        values.add(prefix + suffix);
      }
    }
    for (String regex : patterns) {
      for (String anchor : Arrays.asList("", "^")) {
        String source = anchor + regex;
        PatternExpr expr = compileAtlas(source);
        Assertions.assertNotNull(expr, source);
        Pattern oracle = Pattern.compile("^" + source, Pattern.DOTALL);
        Predicate<String> re2 = re2Predicate(expr);
        for (String value : values) {
          check(oracle, expr, re2, value);
        }
      }
    }
  }

  private void generate(List<String> values, String prefix, String alphabet, int remaining) {
    values.add(prefix);
    if (remaining > 0) {
      for (int i = 0; i < alphabet.length(); ++i) {
        generate(values, prefix + alphabet.charAt(i), alphabet, remaining - 1);
      }
    }
  }

  private void check(Pattern oracle, PatternExpr expr, Predicate<String> re2, String value) {
    boolean expected = oracle.matcher(value).find();
    String message = oracle.pattern() + " on [" + value + "] => " + expr;
    Assertions.assertEquals(expected, expr.matches(value), message);
    Assertions.assertEquals(expected, re2.test(value), message);
  }

  // Compile every serialized leaf with RE2, as a backend would, and combine its results.
  private Predicate<String> re2Predicate(PatternExpr expr) {
    if (expr instanceof PatternExpr.Regex) {
      String regex = Re2PatternMatcherTest.toRe2Pattern(
          ((PatternExpr.Regex) expr).matcher().toString());
      com.google.re2j.Pattern pattern = com.google.re2j.Pattern.compile(
          regex, com.google.re2j.Pattern.DOTALL);
      return value -> pattern.matcher(value).find();
    } else if (expr instanceof PatternExpr.Not) {
      return re2Predicate(((PatternExpr.Not) expr).expr()).negate();
    } else if (expr instanceof PatternExpr.And) {
      List<Predicate<String>> terms = ((PatternExpr.And) expr).exprs().stream()
          .map(this::re2Predicate).collect(Collectors.toList());
      return value -> terms.stream().allMatch(p -> p.test(value));
    } else if (expr instanceof PatternExpr.Or) {
      List<Predicate<String>> terms = ((PatternExpr.Or) expr).exprs().stream()
          .map(this::re2Predicate).collect(Collectors.toList());
      return value -> terms.stream().anyMatch(p -> p.test(value));
    } else {
      throw new AssertionError("unexpected expression: " + expr);
    }
  }
}
