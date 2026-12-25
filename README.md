# Alchemy Lab

**Can there be organisation without any single thing copying itself?**

![Two copies of the same soup, one left still and one stirred. The red family dies out in the still one.](images/shore.gif)

*The same soup twice. The red family can rebuild the gold one, but nothing can rebuild the red. Left still, it dies out. Stirred a little, it lives.*

Alchemy Lab is a small program for watching order appear where nobody put it. You don't need to be a programmer or a chemist to use it. It is one file, it needs nothing but Java, and it never connects to the internet.

## Getting started

1. Install Java 17 or later. [Adoptium](https://adoptium.net) has free versions for Mac, Windows and Linux.
2. Download `AlchemyLab.java`.
3. Open a terminal in the folder where you saved it and type:

```
java AlchemyLab.java
```

There is nothing to compile or install. The **Guide** tab inside the program explains everything on the screen.

## The Soup

![The Soup tab, showing three families of molecules that make one another](images/soup.png)

Imagine a pot of a thousand molecules. Each one is a tiny rule that takes something in and gives something back. When two collide, the first acts on the second, and whatever comes out joins the soup. Another molecule, picked at random, drops out to make room.

Now forbid copying: if a collision would only reproduce one of the pair, it is thrown away. You might expect a mess. Instead, many soups sort themselves into families in which every member is made by the others. Nothing copies itself, yet the set persists.

**Try this:** choose *Worlds*, then *The ladder*, and wait for the verdict to say "Organised". Click a molecule and press *Knock out this kind*. Every copy is gone. Watch how soon the soup rebuilds it.

## The Shore

![The Shore tab, with a hole closing from its edges](images/shore.png)

Here the soup is laid out on a grid, and molecules meet only their neighbours. Some soups have a **root**: one family that can rebuild the others, though they can't rebuild it. It is shown in red.

Left still, the root usually dies out. A little stirring saves it.

**Try this:**

- Lay out *The circle of eight* and press *Run* with the stirring at zero. Then start again at about 10%.
- Choose *A root that holds on* and take the root from the left half. It creeps back from the right.
- Cut a hole and watch it close, or drag on the grid to do some damage of your own.
- Lay out *Ten thousand random molecules* and watch families claim territory.

![Families holding territories on the grid](images/territories.png)

## Kauffman's Networks

![The Kauffman tab, showing every state of a small network draining into a loop](images/kauffman.png)

In the 1960s Stuart Kauffman wired up networks of imaginary genes at random and found that they settled into short, repeating patterns. He called it "order for free".

This tab lets you build them, nudge them and watch them settle. It also shows the price. Many starting points lead to the same pattern, so the network forgets where it began and can't be run backwards. One switch makes the same network reversible. It then remembers everything, and no longer settles.

## What we found on the shore

![Three experiments on the grid](images/experiment.png)

We took 19 soups in which one family was clearly the root, and laid each on a grid of 100 by 100.

| Conditions | Root died out |
| --- | --- |
| Meeting only neighbours, no stirring | 15 of 19 |
| The same, with four neighbours instead of eight | 15 of 19 |
| The same, on a grid four times larger | 15 of 19 |
| Fully stirred | 0 of 19 |

The soup called *The circle of eight* was saved when 5% of meetings and landing places were picked from anywhere on the grid. At 2% it was not reliably saved. *Three families, one root* needed between 5% and 10%.

**What this doesn't show.** These are 19 soups chosen because they had a clear root, not a sample of all possible soups. The ban on copying is imposed from outside. The rule about where new molecules land matters too: if the product always replaces the partner, most roots die even without a grid. And this is a computer model, not real chemistry.

## Checking the science

The program can test itself. It checks the arithmetic of the molecules, repeats the main experiments and confirms that the reversible networks return exactly to where they started:

```
java AlchemyLab.java --selftest
```

It takes a few seconds and should end with "All is well."

## Where the ideas come from

- **The soup** follows AlChemy, by Walter Fontana and Leo Buss: "'The Arrival of the Fittest': Toward a Theory of Biological Organization", *Bulletin of Mathematical Biology* 56, 1994. For a modern re-examination, see Mathis, Patel, Weimer and Forrest, [Self-Organization in Computation and Chemistry: Return to AlChemy](https://arxiv.org/abs/2408.12137), 2024.
- **The networks** are Stuart Kauffman's, described in *At Home in the Universe*, 1995.
- **The reversible switch** uses a method devised by Edward Fredkin.
- **The pictures of molecules** are John Tromp's lambda diagrams.

## Credits

Mario Gianota, with Claude (Anthropic).
