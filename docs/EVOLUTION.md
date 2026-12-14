# The evolutionary engine

This document describes exactly what EvoUI computes. All of it is implemented in `:evolution` and
covered by tests; nothing here is aspirational.

## 1. Representation

An individual is a `Genome` (see `docs/ARCHITECTURE.md`) plus metadata: generation, parents, origin
(`SEED`, `MUTATION`, `CROSSOVER`, `ELITE`, `RESTORED`), the mutation records that produced it, and its
fitness vector. Identity is `SHA-256(canonical JSON)`, which is stable across devices and restarts.

The genotype is deliberately **not** a program. Variation is only possible inside a closed, typed
space, which is what allows the engine to promise that evolution cannot break the app.

## 2. Initialisation

Generation 0 contains:

* the hand-written reference genome (valid by construction), and
* variants produced by applying the mutator twice at rate 1.0 to the reference, keeping only genomes
  that validate and differ from every accepted genome by at least 0.02 genomic distance.

The loop is bounded (30 attempts per slot), so bootstrap always terminates. The result is a population
that is valid, visually diverse and immediately usable.

## 3. Selection

Tournament selection with replacement:

* sample `tournamentSize` (default 3) individuals from the ranked population,
* the highest scalar fitness wins (ties broken by genome id, so the result is deterministic).

Elitism: the top `eliteCount` (default 2) individuals are copied into the next generation **unchanged**
(same genome, origin set to `ELITE`, mutation list cleared). Elites therefore always preserve the best
known interface and its feedback.

Selection pressure is a dial: `tournamentSize = 2` is nearly neutral, `7` is strong. It is exposed in
`EvolutionConfig`.

## 4. Crossover

`GenomeCrossover` performs **block-wise uniform crossover**: each of the seven gene blocks is inherited
from parent A or B with probability 0.5, so a child can combine A's palette with B's navigation without
producing nonsense values.

List genes use **order crossover (OX)**: keep a random prefix of parent A's order, append the remaining
items in parent B's order, deduplicate. This keeps navigation and widget orderings valid permutations.

Crossover is applied with probability `crossoverRate` (default 0.85); otherwise the child is a mutated
copy of a single parent.

## 5. Mutation

`safeMutation(parent, rate)`:

1. For each gene block, draw `U(0,1) < rate`; if true, apply **one** typed edit to that block.
2. If no block was selected (possible at low rates), mutate typography once — a child must differ from
   its parent.
3. `GenomeValidator.normalize()` clamps numbers, drops unknown identifiers, restores required features,
   required destinations and an essential widget, and de-duplicates lists.
4. `GenomeValidator.validate()` must pass. If it does not, the mutation is **rejected** and the parent
   genome is returned unchanged; the generation counts the rejection.

Edit kinds per block:

| Block | Possible edits |
|---|---|
| Typography | family, weight, scale ±N(0, 0.07), line height ±N(0, 0.06), letter spacing ±N(0, 0.015), heading treatment |
| Palette | hue ±N(0, 30°), chroma ±N(0, 0.10), harmony, dark toggle, neutral tint ±N(0, 0.07) |
| Layout | density, corner radius ±N(0, 4 dp), elevation ±N(0, 1.6 dp), card style, grid columns ±1, spacing ±N(0, 0.06) |
| Navigation | style, labels toggle, icon style, add/remove/reorder a destination |
| Motion | animations toggle, duration ±N(0, 0.14), transition, haptics toggle |
| Features | enable/disable an optional feature, reorder |
| Dashboard | reorder widgets, add/remove a widget, layout, header toggle |

Gaussian edits are clamped at ±4σ and then to the gene's legal range, which avoids the heavy tails that
make naive Gaussian mutation jump out of the design space.

## 6. Adaptive mutation rate

A 1/5-success rule with a stagnation trigger:

```
if bestFitness improved by > 0.0001:  rate ← max(minRate, rate × 0.92);  stagnant ← 0
else:                                 stagnant ← stagnant + 1
                                      if stagnant ≥ stagnationWindow: rate ← min(maxRate, rate × 1.18)

if population diversity < diversityFloor: rate ← min(maxRate, rate × 1.08)
rate is clamped to [minRate, maxRate]  (default 0.06 … 0.50)
```

Improvement narrows the search (exploit); stagnation and low diversity widen it (explore). The rate used
for a generation is stored in that generation's statistics and shown on the dashboard.

## 7. Fitness

Six objectives, each normalised to 0…1, combined by normalised weights (defaults in brackets):

```
fitness = 0.55·satisfaction + 0.15·accessibility + 0.12·usability
        + 0.08·efficiency + 0.06·consistency + 0.04·novelty
```

**Satisfaction** — explicit feedback only. Ratings (1–5) are rescaled to 0–1; `OVERALL` counts twice;
unrated genomes sit at a neutral prior:

```
s = (0.5·2 + Σ ratings) / (2 + n)
s += 0.08 · (likes − dislikes) / (likes + dislikes + 2)
s += 0.10 · (wins/(wins+losses) − 0.5)
s −= min(0.15, 0.05 · rejections)
```

Behavioural signals, when explicitly enabled, contribute at most `+0.02`: frequency is never treated as
satisfaction.

**Accessibility** — WCAG contrast margin (45%), type scale (20%), nav labels (15%), spacing (12%),
haptics (8%).

**Usability** — navigation size (35%), widget load (25%), density/column fit (20%), line-height rhythm
(10%), heading treatment (10%).

**Efficiency** — feature coverage (45%), navigation focus (30%), widget focus (25%), search bonus (+0.05).

**Consistency** — palette harmony (30%), card style/elevation coherence (25%), letter-spacing vs scale
(15%), bold + large type (10%), motion coherence (10%), radius vs density (10%).

**Novelty** — mean genomic distance to the rest of the population, recomputed each generation. This is
what keeps a visually collapsed population from stagnating; it is a small weight by default.

`FitnessVector` also exposes Pareto dominance and `paretoFront()` for future multi-objective selection.
The Laboratory can therefore show which candidates are non-dominated even though selection currently
uses scalarised fitness.

## 8. Genomic distance and diversity

Distance is a weighted mean of normalised gene deltas: numeric genes by range, hue by circular distance,
categorical genes as 0/1, sets by Jaccard distance, orders by a normalised inversion count. The result
is in 0…1.

Population diversity is the mean pairwise distance; unique share and distinct-genome count are stored per
generation. Below `diversityFloor` (0.30) the mutation controller accelerates.

## 9. Reproducibility

* `EvoRandom` is xorshift64* with a documented algorithm and a `state()` snapshot.
* The engine is constructed with an explicit seed. The repository seeds generation *N* with
  `userSeed + N·7919`, so re-running generation N produces the same N+1 population for the same feedback
  and configuration.
* All sorting has a deterministic tie-break (genome id), so no operation depends on map iteration order.
* Tests assert: same seed → identical ids and fitness; different seeds → different populations.

## 10. Parameters

| Parameter | Default | Range | Effect |
|---|---|---|---|
| `populationSize` | 18 | 6–48 | search breadth and cost |
| `eliteCount` | 2 | 1–size/2 | preserves best genomes |
| `tournamentSize` | 3 | 2–7 | selection pressure |
| `crossoverRate` | 0.85 | 0–1 | recombination frequency |
| `baseMutationRate` | 0.22 | min–max | initial exploration |
| `minMutationRate` | 0.06 | 0–1 | exploitation floor |
| `maxMutationRate` | 0.50 | min–1 | exploration ceiling |
| `adaptiveMutation` | true | — | enables the 1/5 rule |
| `stagnationWindow` | 2 | 1–20 | generations before acceleration |
| `maxChildAttempts` | 10 | 1–50 | repair attempts before fallback |
| `diversityFloor` | 0.30 | 0–1 | diversity trigger |
| `seed` | per install | — | reproducibility |
| fitness weights | 0.55/0.15/0.12/0.08/0.06/0.04 | 0–1 each | objective balance |

`EvolutionConfig.sanitized()` clamps every value, so an imported configuration cannot destabilise a run.

## 11. Adding to the engine

* **New objective** – add an `Objective` entry, a `FitnessWeights` field, a term in `FitnessEvaluator`
  and a weight slider appears automatically (the Settings screen iterates `Objective.entries`).
* **New operator** – implement `(List<Individual>, Map<String, CandidateFeedback>) -> NextGenerationResult`
  and call it from the repository; persistence and UI speak `Population`, not the engine.
* **Island model** – run *k* engines with different seeds and migrate the best individual every *m*
  generations; `Population` is already a complete, serialisable snapshot.
* **NSGA-II** – `FitnessVector.dominates` and `paretoFront` exist; replace tournament ranking with
  non-dominated sorting plus crowding distance.
* **Novelty search** – replace scalar comparison in `tournament` with archive distance; the novelty
  objective already computes the raw signal.

None of these are enabled by default: EvoUI ships a correct, bounded, testable GA first.