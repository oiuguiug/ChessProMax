local values = { P=10, N=30, B=30, R=50, Q=90, K=0, p=-10, n=-30, b=-30, r=-50, q=-90, k=0 }
function piece_value(p) return values[p] or 0 end
function must_capture() return true end
function eval_scale() return 1.0 end
