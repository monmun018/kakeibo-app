"""Behavioral regressions for model failures and winner-only calibration."""

import pytest
from catboost import CatBoostError, CatBoostRanker, Pool

from app.jp_kie import ranker as ranker_module
from app.jp_kie.contracts import FieldCandidate
from app.jp_kie.ranker import JpFieldRanker
from training.calibrate import PlattCalibrator


@pytest.fixture
def candidates():
    return [
        FieldCandidate(
            candidate_id="total", field="totalAmount",
            raw_text="合計 1540", normalized_value="1540",
        ),
        FieldCandidate(
            candidate_id="subtotal", field="totalAmount",
            raw_text="小計 1400", normalized_value="1400",
        ),
        FieldCandidate(
            candidate_id="null", field="totalAmount",
            raw_text="", normalized_value=None, is_null=True,
        ),
    ]


@pytest.fixture
def model_path(tmp_path):
    # Only the second feature varies, so prediction requires that column.
    pool = Pool(
        data=[[0, 0], [0, 1], [0, 2], [0, 3]],
        label=[0, 1, 0, 1],
        group_id=[0, 0, 1, 1],
    )
    model = CatBoostRanker(
        iterations=4, depth=2, loss_function="PairLogit",
        random_seed=42, thread_count=1, allow_writing_files=False,
    )
    model.fit(pool, verbose=False)
    path = tmp_path / "model_totalAmount.cbm"
    model.save_model(str(path))
    return path


@pytest.mark.parametrize("feature_names", [None, [], ["f1"]])
def test_loaded_model_schema_failure_raises_instead_of_scoring_rules(
    model_path, candidates, feature_names,
):
    ranker = JpFieldRanker(
        field="totalAmount", model_path=model_path,
        feature_names=feature_names,
    )
    features = [{"f1": 0, "f2": 1, "has_total_keyword": 1}]

    with pytest.raises(RuntimeError) as error:
        ranker.predict_candidates(candidates[:1], features)

    assert isinstance(error.value, ranker_module.JpRankerPredictionError)
    if feature_names:
        assert isinstance(error.value.__cause__, CatBoostError)


@pytest.mark.parametrize(
    "raw_scores,threshold,winner_id",
    [
        ([3.0, 1.0, -1.0], 0.0, "total"),
        ([3.0, 1.0, -1.0], 0.5, "null"),
        ([-1.0, 1.0, 3.0], 0.0, "null"),
        ([3.0, 3.0, -1.0], 0.0, "total"),
    ],
)
def test_negative_platt_scale_preserves_raw_winner_and_its_confidence(
    candidates, raw_scores, threshold, winner_id,
):
    calibrator = PlattCalibrator(scale=-1.0, bias=2.0)
    ranker = JpFieldRanker(
        field="totalAmount", threshold=threshold,
        calibrator_params=calibrator.to_dict(),
    )

    winner, confidence = ranker.select_best(candidates, raw_scores)

    assert winner.candidate_id == winner_id
    # The raw winner scores 3: sigmoid(-3 + 2) = 0.26894142137.
    assert confidence == pytest.approx(0.26894142137)


def test_negative_platt_scale_creates_null_when_raw_winner_is_below_threshold(
    candidates,
):
    ranker = JpFieldRanker(
        field="totalAmount", threshold=0.5,
        calibrator_params=PlattCalibrator(scale=-1.0, bias=2.0).to_dict(),
    )

    winner, confidence = ranker.select_best(candidates[:2], [3.0, 1.0])

    assert winner.is_null
    assert winner.normalized_value is None
    assert confidence == pytest.approx(0.26894142137)


def test_fitted_negative_calibrator_does_not_replace_the_raw_winner(candidates):
    calibrator = PlattCalibrator.fit(
        scores=[-3.0, -2.0, -1.0, 1.0, 2.0, 3.0],
        labels=[1, 1, 1, 0, 0, 0],
    )
    assert calibrator.scale < 0
    ranker = JpFieldRanker(
        field="totalAmount", threshold=0.0,
        calibrator_params=calibrator.to_dict(),
    )

    winner, confidence = ranker.select_best(candidates, [3.0, 1.0, -1.0])

    assert winner.candidate_id == "total"
    assert 0.0 < confidence < 0.5


def test_saturated_calibration_does_not_turn_distinct_raw_scores_into_a_tie(
    candidates,
):
    ranker = JpFieldRanker(field="totalAmount")

    winner, confidence = ranker.select_best(candidates, [60.0, 70.0, 0.0])

    assert winner.candidate_id == "subtotal"
    assert confidence == 1.0
