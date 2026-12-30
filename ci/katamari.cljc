[#?(:jolt :jolt :lcljs :lcljs :default :unknown)
 #?@(:clj [:clj] :cljs [:cljs])
 #?(:clj #?(:jolt :shared :else :bad) :cljs #?(:lcljs :shared :none :bad))
 #?(:default :first :clj :late :cljs :late)
 (count "😀")
 (= 1 1.0)
 (boolean (re-find #"(?i)ab" "Ab"))]
