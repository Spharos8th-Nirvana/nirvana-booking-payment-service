-- 값이 있을 때만 좌석을 되돌린다. 만료된 키를 인원 수로 새로 만들지 않게 한다. (BK-07)
if redis.call('EXISTS', KEYS[1]) == 0 then
  return 0
end
redis.call('INCRBY', KEYS[1], ARGV[1])
return 1
