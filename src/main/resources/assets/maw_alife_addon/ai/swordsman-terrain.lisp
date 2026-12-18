;; Java supplies block/collision observations; Lisp owns movement limits and priorities.
(defun terrain-candidate (dx dz index)
  (let* ((length (max 0.0001 (sqrt (+ (* dx dx) (* dz dz)))))
         (distance (min length (if (= index 8) 1.1 2.75)))
         (angle (cond ((= index 1) (/ pi 4)) ((= index 2) (/ pi -4))
                      ((= index 3) (/ pi 2)) ((= index 4) (/ pi -2))
                      ((= index 5) (* pi 0.75)) ((= index 6) (* pi -0.75))
                      ((= index 7) pi) (t 0)))
         (x (/ dx length)) (z (/ dz length)))
    (values (* distance (- (* x (cos angle)) (* z (sin angle))))
            (* distance (+ (* x (sin angle)) (* z (cos angle)))))))

(defun terrain-score (supported clear hazard drop rise roughness goal-error
                       enemy-distance original-distance reach retreat has-enemy burst best)
  (let* ((safe (and supported clear (not hazard)
                    (<= drop (if burst 0.55 1.05))
                    (<= rise (if burst 0.2 1.05))))
         (escape (- enemy-distance original-distance))
         (score (if (and safe (or (not retreat) (not has-enemy) (>= escape 0.1)))
                    (- (+ 100 (if (and retreat has-enemy) (* escape 6) 0))
                       (* goal-error 2) (* roughness 2.5)
                       (if (and has-enemy (not retreat))
                           (* (abs (- enemy-distance (max 1.3 (- reach 0.2)))) 0.8) 0))
                    -1000000)))
    (values score (> score best))))

(defun terrain-route-safe (supported clear hazard drop rise)
  (and supported clear (not hazard) (<= drop 1.05) (<= rise 1.05)))

;; Escape may cross the danger already underfoot, but must not re-enter it after reaching safety.
(defun terrain-escape (started-danger touched-danger ended-danger returned-danger)
  (not (or ended-danger returned-danger (and touched-danger (not started-danger)))))

(defun terrain-priority (danger)
  (if danger :retreat :hold))

(defun terrain-hazard (expected-damage mobility-risk)
  (or (> expected-damage 0) mobility-risk))
