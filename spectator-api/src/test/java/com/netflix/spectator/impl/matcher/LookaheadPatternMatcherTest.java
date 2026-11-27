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

import java.util.Arrays;
import java.util.regex.Pattern;

public class LookaheadPatternMatcherTest {

  @Test
  public void unsafeConversionsPreserveMatching() {
    for (String[] example : new String[][] {
        {"^a*(?=ab)b", "ab"}, {"^.*foo-(?!bar)", "foo-bar foo-baz"}
    }) {
      PatternMatcher matcher = PatternMatcher.compile(example[0]);
      boolean expected = Pattern.compile(example[0]).matcher(example[1]).find();
      Assertions.assertEquals(expected, matcher.matches(example[1]), example[0]);
      Assertions.assertNull(matcher.toPatternExpr(32));
      Assertions.assertNull(matcher.ignoreCase().toPatternExpr(32));
      Assertions.assertNull(legacyMatcher(example[0]).toPatternExpr(32));
    }
  }

  @Test
  public void sourceRestrictionsSurviveDerivedObjectsAndSerialization() {
    for (String source : Arrays.asList(
        "^(?=a)a|b", "^(?=a)\\Qa\\E", "^(?=a)a|^(?=b)b",
        "^(?=a)[a&&b]|b", "^(?=a)\\Qa\\E[a&&b]")) {
      PatternMatcher matcher = PatternMatcher.compile(source);
      Assertions.assertNull(matcher.toPatternExpr(32), source);
      Assertions.assertNull(matcher.ignoreCase().toPatternExpr(32), source);
      Assertions.assertNull(MatcherSerializationTest.checkSerde(matcher).toPatternExpr(32), source);
      Assertions.assertNull(PatternMatcher.compile(matcher.toString()).toPatternExpr(32), source);
      for (PatternMatcher branch : matcher.expandOrClauses(32)) {
        Assertions.assertNull(branch.toPatternExpr(32), source);
        Assertions.assertNull(branch.ignoreCase().toPatternExpr(32), source);
        Assertions.assertNull(MatcherSerializationTest.checkSerde(branch).toPatternExpr(32), source);
      }
    }
  }

  @Test
  public void eligibleObjectsSurviveCaseExpansionAndSerialization() {
    PatternMatcher matcher = PatternMatcher.compile("^^(?=ab|ac)(?!ad)a[bc]");
    Assertions.assertNotNull(matcher.toPatternExpr(2));
    PatternMatcher[] matchers = {matcher.ignoreCase(),
        MatcherSerializationTest.checkSerde(matcher),
        PatternMatcher.compile(matcher.toString()),
        PatternMatcher.compile("(?i)^^(?=ab|ac)(?!ad)a[bc]")};
    for (PatternMatcher m : matchers) {
      PatternExpr expr = m.toPatternExpr(2);
      Assertions.assertNotNull(expr);
      for (String value : Arrays.asList("ab", "ac", "ad", "AB", "AC", "AD", "zab")) {
        Assertions.assertEquals(m.matches(value), expr.matches(value), value);
      }
    }
    for (PatternMatcher branch : matcher.expandOrClauses(2)) {
      PatternExpr expr = branch.toPatternExpr(2);
      Assertions.assertNotNull(expr);
      Assertions.assertEquals(branch.matches("ab"), expr.matches("ab"));
      Assertions.assertEquals(branch.matches("ac"), expr.matches("ac"));
    }
  }

  @Test
  public void boundedPositiveAlternatives() {
    PatternMatcher matcher = PatternMatcher.compile("^(?=a|b)(?=a|c)[a-z]");
    Assertions.assertNull(matcher.toPatternExpr(0));
    Assertions.assertNull(matcher.toPatternExpr(3));
    PatternExpr expr = matcher.toPatternExpr(4);
    Assertions.assertNotNull(expr);
    Assertions.assertTrue(expr.matches("a"));
    Assertions.assertFalse(expr.matches("b"));
    Assertions.assertFalse(expr.matches("c"));
    Assertions.assertNull(matcher.expandOrClauses(3));
    PatternExpr negative = PatternMatcher.compile("^(?!a|b)[a-z]").toPatternExpr(1);
    Assertions.assertNotNull(negative);
    Assertions.assertTrue(negative.matches("c"));
    Assertions.assertFalse(negative.matches("a"));
  }

  @Test
  public void plainPatternBoundsRemainCompatible() {
    PatternMatcher plain = PatternMatcher.compile("^abc");
    for (int max : new int[] {-1, 0, 1}) {
      Assertions.assertEquals(plain.toPatternExpr(1), plain.toPatternExpr(max));
    }
    // The source still contained a lookahead even if optimization removed it.
    Assertions.assertNull(PatternMatcher.compile("^(?=)abc").toPatternExpr(0));
  }

  @Test
  public void anyFailedAlternativeDeclinesTheEntireExpression() {
    Matcher simple = new CharSeqMatcher("ok");
    Matcher unsupported = new RepeatMatcher(new CharSeqMatcher('a'), 1, 1001);
    Assertions.assertNull(OrMatcher.create(simple, unsupported).toPatternExpr(32));
    Assertions.assertNull(OrMatcher.create(unsupported, simple).toPatternExpr(32));
    Matcher unsafe = new IndexOfMatcher("foo-", new NegativeLookaheadMatcher(
        new CharSeqMatcher("bar")));
    Assertions.assertNull(OrMatcher.create(simple, unsafe).toPatternExpr(32));
  }

  @Test
  public void ordinaryMatcherPropertiesArePreserved() {
    PatternMatcher matcher = PatternMatcher.compile("^foobar-(?!bad)good$");
    Assertions.assertEquals("foobar-", matcher.prefix());
    Assertions.assertEquals("foobar-", matcher.containedString());
    Assertions.assertEquals(11, matcher.minLength());
    Assertions.assertTrue(matcher.isStartAnchored());
    Assertions.assertTrue(matcher.isEndAnchored());
    Assertions.assertTrue(matcher.trigrams().contains("foo"));
    Assertions.assertTrue(matcher.trigrams().contains("goo"));
    Assertions.assertFalse(matcher.trigrams().contains("bad"));
    Assertions.assertFalse(matcher.matches("xxxxxxxgood"));
    Assertions.assertTrue(matcher.matchesAfterPrefix("xxxxxxxgood"));
    Assertions.assertTrue(matcher.ignoreCase().matches("FOOBAR-GOOD"));
    Assertions.assertNull(matcher.toSqlPattern());
    Assertions.assertNull(matcher.toPatternExpr(32));
  }

  @Test
  public void equalityIncludesConversionEligibility() {
    PatternMatcher delegate = new PositiveLookaheadMatcher(new CharSeqMatcher('a'));
    PatternMatcher eligible = new LookaheadPatternMatcher(delegate, true, "^(?=a)");
    PatternMatcher declined = new LookaheadPatternMatcher(delegate, false, "(?=a)");
    Assertions.assertNotEquals(eligible, declined);
    Assertions.assertNotEquals(delegate, eligible);
    Assertions.assertNotEquals(eligible, delegate);
  }

  @Test
  public void legacySerializationHasStructuralSafetyWithoutSourceProvenance() {
    Matcher unsafe = legacyMatcher("^a*(?=ab)b");
    Assertions.assertNull(MatcherSerializationTest.checkSerde(unsafe).toPatternExpr(32));
    Matcher formerlyQuoted = legacyMatcher("^(?=a)\\Qa\\E");
    PatternExpr expr = MatcherSerializationTest.checkSerde(formerlyQuoted).toPatternExpr(32);
    Assertions.assertNotNull(expr);
    Assertions.assertTrue(expr.matches("a"));
    Assertions.assertFalse(expr.matches("b"));
  }

  @Test
  public void unnormalizedCompilerWrapperConservativelyDeclines() {
    Matcher raw = new Parser("^.*(^(?=a)a).*$").parse();
    Assertions.assertNull(raw.toPatternExpr(32));
    Assertions.assertNull(raw.ignoreCase().toPatternExpr(32));
    Assertions.assertNotNull(PatternMatcher.compile("^(?=a)a").toPatternExpr(32));
    Assertions.assertNull(PatternMatcher.compile("^.*^(?=a)a").toPatternExpr(32));
  }

  @Test
  public void compilerWrapperAndPlainPatternBehaviorStayIntact() {
    Assertions.assertTrue(PatternMatcher.compile("a)(b").matches("ab"));
    PatternMatcher escaped = PatternMatcher.compile("^(?=a)a)(b");
    Assertions.assertTrue(escaped.matches("ab"));
    Assertions.assertNull(escaped.toPatternExpr(32));
    PatternMatcher plain = PatternMatcher.compile("^(abc|def).*");
    Assertions.assertFalse(plain instanceof LookaheadPatternMatcher);
    Assertions.assertNotNull(plain.toPatternExpr(2));
    Assertions.assertNull(plain.toPatternExpr(1));
  }

  private Matcher legacyMatcher(String source) {
    return Optimizer.optimize(new Parser(
        PatternUtils.expandEscapedChars("^.*(" + source + ").*$")).parse());
  }
}
