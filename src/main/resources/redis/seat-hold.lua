-- 남은 좌석 확인과 차감을 한 번에 한다. -1: 값 없음, 0: 매진, 1: 차감함. (BK-07)
local remaining = redis.call('GET', KEYS[1])
if not remaining then
  return -1
end
local headcount = tonumber(ARGV[1])
if tonumber(remaining) < headcount then
  return 0
end
redis.call('DECRBY', KEYS[1], headcount)
return 1
