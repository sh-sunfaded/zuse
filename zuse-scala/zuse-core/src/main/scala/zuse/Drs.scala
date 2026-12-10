package zuse

import scala.collection.immutable.TreeSet

/** Discourse Representation Structure（照応解決そのものは Phase 2）。 */
final case class Drs(domain: TreeSet[String], conditions: List[String]):
  override def toString: String = s"D={${domain.mkString(", ")}} · Con={${conditions.mkString(" · ")}}"

object Drs:
  /** QLF から DRS を構築する。議論領域は登場する個体定数、条件は標準読み。 */
  def ausQlf(qlf: Qlf): Drs =
    val terme  = qlf.quantoren.flatMap(_.restrictor.args) ++ qlf.atom.args
    val domain = TreeSet.from(terme.collect { case Term.Konst(c) => c })
    Drs(domain, List(qlf.lesarten._1))
