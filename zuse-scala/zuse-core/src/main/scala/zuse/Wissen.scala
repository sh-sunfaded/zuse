package zuse

/** 知識ベース。状態はすべてここに集約される（var はこのクラスのフィールドでのみ許可）。 */
@SuppressWarnings(Array("org.wartremover.warts.Var"))
final class Wissen private (anfangsLexikon: Lexikon):
  var lexikon: Lexikon = anfangsLexikon
  var spur: List[Spur] = Nil
  var trace: Boolean   = false
  var offen: Boolean   = false

  /** 溜まったトレースを取り出して空にする（cli が stderr に出す）。 */
  def nimmSpur(): List[Spur] =
    val s = spur
    spur = Nil
    s

  def spurAnhaengen(s: List[Spur]): Unit = spur = spur ++ s

object Wissen:
  /** 初期セッション。同梱の lexikon.json を読み込む。 */
  def neu(): Either[String, Wissen] = Lexikon.standard().map(l => new Wissen(l))
