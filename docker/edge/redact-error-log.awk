# Masks the query values an nginx error line quotes: the request line, the upstream URL and the
# referrer keep their path and the "?", the rest of the query becomes "***", the shape the Alloy
# edge masks produce. The code in a link to a shared route or loadout becomes "***" wherever the line
# quotes it (REQ-TRADE-089). Other lines pass unchanged; every line is flushed at once.

BEGIN {
  nfollow = split("subrequest upstream host referrer", follow, " ")
}

{
  line = mask(mask_share_code($0), "request", 1)
  line = mask(line, "upstream", 0)
  line = mask(line, "referrer", 0)
  print line
  fflush()
}

# Masks the segment after /trade-routes/code/ and /loadouts/code/ at every place in s.
function mask_share_code(s,    out, link, prefix) {
  out = ""
  while (match(tolower(s), /\/(trade-routes|loadouts)\/code\/[^\/?# "]+/)) {
    link = substr(s, RSTART, RLENGTH)
    prefix = index(tolower(link), "/code/") + length("/code/") - 1
    out = out substr(s, 1, RSTART - 1) substr(link, 1, prefix) "***"
    s = substr(s, RSTART + RLENGTH)
  }
  return out s
}

# Masks the query of the quoted field `key`; keep_protocol keeps a request line's trailing " HTTP/x".
function mask(line, key, keep_protocol,    marker, start, rest, len, value, q, p, tail) {
  marker = ", " key ": \""
  start = index(line, marker)
  if (start == 0) return line
  start += length(marker)
  rest = substr(line, start)
  len = value_length(rest)
  value = substr(rest, 1, len)
  q = index(value, "?")
  if (q == 0) return line
  tail = ""
  if (keep_protocol) {
    p = last_index(value, " HTTP/")
    if (p > q) tail = substr(value, p)
  }
  return substr(line, 1, start - 1) substr(value, 1, q) "***" tail substr(rest, len + 1)
}

# Length of the quoted value at the start of s: up to the next `", <field>: "` nginx writes after
# it, or up to the closing quote at the end of the line; a line nginx truncated has neither.
function value_length(s,    len, i, p) {
  len = length(s)
  if (substr(s, len, 1) == "\"") len--
  for (i = 1; i <= nfollow; i++) {
    p = index(s, "\", " follow[i] ": \"")
    if (p > 0 && p - 1 < len) len = p - 1
  }
  return len
}

# Position of the last occurrence of t in s, 0 when there is none.
function last_index(s, t,    pos, p) {
  pos = 0
  while ((p = index(substr(s, pos + 1), t)) > 0) pos += p
  return pos
}
