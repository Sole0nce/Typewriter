package com.typewritermc.realm.formula

import com.typewritermc.formula.Formula
import com.typewritermc.formula.Var
import com.typewritermc.realm.routeFixtureCatalog
import com.typewritermc.realm.testing.RealmFixture
import com.typewritermc.realm.testing.booleanUse
import com.typewritermc.realm.testing.errorsOn
import com.typewritermc.realm.testing.formulaPage
import com.typewritermc.realm.testing.intUse
import com.typewritermc.realm.testing.refTo
import com.typewritermc.realm.testing.settle
import com.typewritermc.realm.testing.withSetup
import com.typewritermc.setup.setup
import com.typewritermc.stored.Requirement
import com.typewritermc.stored.RequirementScope
import com.typewritermc.testing.routes.FixtureContextEntryDefinition
import com.typewritermc.types.functionUse
import com.typewritermc.types.use
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import skirout.kernel.v1.resource_id.ResourceId

private fun rule(
    condition: String,
    message: Var<String, RequirementScope<Int>> = Var.Value(""),
) = listOf(Requirement<Int>(Var.Computed(Formula(condition)), message))

private fun RealmFixture.problems(resource: ResourceId) = errorsOn(resource).map { it.code to it.message }

/** What a creator reads about the requirements of a variable while writing them. */
val RequirementFindingsTest by testSuite {
    test("a requirement reads the value and the previous one, fixed content and functions of them") {
        val page =
            setup("requirements-pure") {
                formulaPage {
                    definition("limit", intUse, 100)
                    formula("within", functionUse(parameters = listOf("amount" to intUse), result = booleanUse), "amount <= limit")
                    variable(
                        "purse",
                        requirements = rule("within(value) and value >= previous - 50", Var.Computed(Formula("\"Over ${'$'}{limit}\""))),
                    )
                }
            }
        withSetup(page, catalog = routeFixtureCatalog) { demo ->
            settle()
            errorsOn(demo.named("purse")).shouldBeEmpty()
        }
    }

    test("what a requirement reads beyond them is found at the rule, also behind a definition") {
        val page =
            setup("requirements-live") {
                formulaPage {
                    variable("cap")
                    formula("doubled_cap", intUse, "cap * 2")
                    formula("this_hour", intUse, "now.hour")
                    formula("die", functionUse(result = intUse), "random(1, 6)")
                    variable("direct", requirements = rule("value <= cap"))
                    variable("hidden", requirements = rule("value <= doubled_cap"))
                    variable("timed", requirements = rule("value <= this_hour"))
                    variable("rolled", requirements = rule("value <= die()"))
                    variable("thrown", requirements = rule("chance(0.5)"))
                }
            }
        withSetup(page, catalog = routeFixtureCatalog) { demo ->
            settle()
            val cap = listOf("requirement_reads_more" to "A requirement can only read `value` and `previous`, not the variable `cap`.")
            problems(demo.named("direct")) shouldBe cap
            problems(demo.named("hidden")) shouldBe cap
            problems(demo.named("timed")) shouldBe
                listOf("requirement_reads_more" to "A requirement can only read `value` and `previous`, not the clock.")
            for (name in listOf("rolled", "thrown")) {
                problems(demo.named(name)) shouldBe
                    listOf("requirement_reads_more" to "A requirement can only read `value` and `previous`, not a random roll.")
            }
        }
    }

    test("naming an entry reads none of its formulas, and a computed field of it is found, also through a reference") {
        val page =
            setup("requirements-references") {
                formulaPage {
                    variable("coins")
                    contextual("boss", "coins * 2")
                    formula("chief", refTo(FixtureContextEntryDefinition.id.use()), "boss")
                    variable("named", requirements = rule("value >= 0 or chief == boss"))
                    variable("titled", requirements = rule("value >= 0 or chief.name == \"Boss\""))
                    variable("direct", requirements = rule("value <= boss.chained"))
                    variable("behind", requirements = rule("value <= chief.chained"))
                }
            }
        withSetup(page, catalog = routeFixtureCatalog) { demo ->
            settle()
            problems(demo.named("named")).shouldBeEmpty()
            problems(demo.named("titled")).shouldBeEmpty()
            problems(demo.named("direct")) shouldBe
                listOf("requirement_reads_more" to "A requirement can only read `value` and `previous`, not the variable `coins`.")
            problems(demo.named("behind")) shouldBe
                listOf("requirement_reads_more" to "A requirement can only read `value` and `previous`, not `chained` through a reference.")
        }
    }

    test("a default its own requirements refuse is found at the default") {
        val page =
            setup("requirements-default") {
                formulaPage {
                    variable("purse", Var.Computed(Formula("0 - 5")), rule("value >= 0", Var.Value("Insufficient funds")))
                    variable("level", Var.Value(1), rule("10 / (value - 1) > 0"))
                }
            }
        withSetup(page, catalog = routeFixtureCatalog) { demo ->
            settle()
            problems(demo.named("purse")) shouldBe
                listOf("default_refused" to "The default does not meet a requirement: Insufficient funds")
            problems(demo.named("level")) shouldBe listOf("formula_failed" to "This formula failed: it divides by zero.")
        }
    }
}
