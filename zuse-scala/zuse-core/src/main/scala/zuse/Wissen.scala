package zuse

/** 知識ベース。状態はすべてここに集約される（var はこのクラスのフィールドでのみ許可）。 */
@SuppressWarnings(Array("org.wartremover.warts.Var"))
final class Wissen:
  var spur: List[Spur] = Nil
  var trace: Boolean   = false
  var offen: Boolean   = false

  /** 溜まったトレースを取り出して空にする（cli が stderr に出す）。 */
  def nimmSpur(): List[Spur] =
    val s = spur
    spur = Nil
    s

object Wissen:
  def neu(): Wissen = new Wissen
